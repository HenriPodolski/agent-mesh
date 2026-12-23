package com.webjected.agentmesh.data.local.llm

import android.content.Context
import android.util.Base64
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.webjected.agentmesh.data.remote.llm.LlmRequest
import com.webjected.agentmesh.data.remote.llm.LlmStreamEvent
import com.webjected.agentmesh.ui.model.ErrorActionType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

enum class LocalBackendStatus {
    IDLE,
    GPU,
    CPU_FALLBACK,
}

data class LocalRuntimeStatus(
    val backend: LocalBackendStatus = LocalBackendStatus.IDLE,
    val fallbackReason: String? = null,
)

/**
 * On-device inference client backed by Google LiteRT-LM (`com.google.ai.edge.litertlm`).
 *
 * Manages a single active [Engine] instance at a time, tries GPU acceleration with automatic
 * CPU fallback, and exposes [releaseEngine] for `ComponentCallbacks2.onTrimMemory` so Android
 * LMKD does not kill the app under memory pressure.
 */
class LiteRtLmClient(
    private val context: Context,
    private val memoryMonitor: DeviceMemoryMonitor,
) {
    private val engineMutex = Mutex()
    @Volatile
    private var loadedModelPath: String? = null
    @Volatile
    private var activeEngine: Engine? = null

    private val _runtimeStatus = MutableStateFlow(LocalRuntimeStatus())
    val runtimeStatus: StateFlow<LocalRuntimeStatus> = _runtimeStatus.asStateFlow()

    fun streamChat(
        request: LlmRequest,
        modelFilePath: String,
    ): Flow<LlmStreamEvent> = callbackFlow {
        val file = File(modelFilePath)
        if (modelFilePath.isBlank() || !file.exists() || !file.isFile) {
            trySend(
                LlmStreamEvent.Error(
                    message = "Local model file is not installed on this device yet. Download or import a .litertlm bundle in Settings → Local Models.",
                    actionType = ErrorActionType.OPEN_LOCAL_MODELS,
                ),
            )
            close()
            return@callbackFlow
        }

        val mem = memoryMonitor.snapshot()
        if (mem.isLowMemory) {
            releaseEngine()
            trySend(
                LlmStreamEvent.Error(
                    message = "Device memory is critically low (${"%.1f".format(mem.availableRamGb)} GB free). Close background apps or switch to a smaller model.",
                    actionType = ErrorActionType.OPEN_MODEL_SELECTOR,
                ),
            )
            close()
            return@callbackFlow
        }

        val engine = try {
            getOrLoadEngine(file.absolutePath)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            trySend(
                LlmStreamEvent.Error(
                    message = "Could not load local LiteRT-LM model: ${t.message ?: t::class.simpleName}",
                    retryable = false,
                ),
            )
            close()
            return@callbackFlow
        }

        val priorMessages = request.messages.dropLast(1).mapNotNull { msg ->
            when (msg.role) {
                "user" -> Message.user(msg.content)
                "assistant" -> Message.model(msg.content)
                else -> null
            }
        }
        val latest = request.messages.lastOrNull()
        if (latest == null) {
            trySend(LlmStreamEvent.Completed())
            close()
            return@callbackFlow
        }

        val userParts = buildList<Content> {
            latest.images.forEach { img ->
                runCatching { Base64.decode(img.base64Data, Base64.DEFAULT) }
                    .getOrNull()
                    ?.let { add(Content.ImageBytes(it)) }
            }
            if (latest.content.isNotBlank()) {
                add(Content.Text(latest.content))
            }
        }
        val userMessage = if (userParts.size == 1 && userParts.first() is Content.Text) {
            Message.user((userParts.first() as Content.Text).text)
        } else {
            Message.user(Contents.of(userParts))
        }

        val conversation: Conversation = try {
            val config = ConversationConfig(
                systemInstruction = request.systemPrompt
                    .takeIf { it.isNotBlank() }
                    ?.let { Contents.of(it) },
                initialMessages = priorMessages,
            )
            engine.createConversation(config)
        } catch (t: Throwable) {
            trySend(
                LlmStreamEvent.Error(
                    message = "Failed to start local inference session: ${t.message ?: t::class.simpleName}",
                ),
            )
            close()
            return@callbackFlow
        }

        ensureActive()

        try {
            conversation.sendMessageAsync(
                message = userMessage,
                callback = object : MessageCallback {
                    override fun onMessage(message: Message) {
                        if (!isActive) return
                        val thoughtChunk = message.channels["thought"]
                        if (!thoughtChunk.isNullOrEmpty()) {
                            trySend(LlmStreamEvent.ThinkingDelta(thoughtChunk))
                        }
                        val textChunk = message.contents.contents
                            .filterIsInstance<Content.Text>()
                            .joinToString(separator = "") { it.text }
                        if (textChunk.isNotEmpty()) {
                            trySend(LlmStreamEvent.ContentDelta(textChunk))
                        }
                    }

                    override fun onDone() {
                        if (isActive) {
                            trySend(LlmStreamEvent.Completed("stop"))
                        }
                        close()
                    }

                    override fun onError(throwable: Throwable) {
                        if (isActive && throwable !is CancellationException) {
                            trySend(
                                LlmStreamEvent.Error(
                                    message = "Local inference error: ${throwable.message ?: throwable::class.simpleName}",
                                    retryable = true,
                                ),
                            )
                        }
                        close()
                    }
                },
            )
        } catch (t: Throwable) {
            runCatching { conversation.close() }
            trySend(
                LlmStreamEvent.Error(
                    message = "Failed to stream from local model: ${t.message ?: t::class.simpleName}",
                ),
            )
            close()
            return@callbackFlow
        }

        awaitClose {
            runCatching { conversation.cancelProcess() }
            runCatching { conversation.close() }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun getOrLoadEngine(modelPath: String): Engine = engineMutex.withLock {
        val current = activeEngine
        if (current != null && loadedModelPath == modelPath && current.isInitialized()) {
            return@withLock current
        }

        // Release previous model before loading a new one to keep peak RAM minimal
        runCatching { current?.close() }
        activeEngine = null
        loadedModelPath = null

        runCatching { Engine.setNativeMinLogSeverity(LogSeverity.ERROR) }
        val cachePath = File(context.cacheDir, "litertlm_cache").apply { mkdirs() }.absolutePath

        val gpuAttempt = runCatching {
            val cfg = EngineConfig(
                modelPath = modelPath,
                backend = Backend.GPU(),
                maxNumTokens = DEFAULT_MAX_TOKENS,
                cacheDir = cachePath,
            )
            Engine(cfg).also { it.initialize() }
        }

        val initialized = gpuAttempt.getOrElse { gpuError ->
            val cpuCfg = EngineConfig(
                modelPath = modelPath,
                backend = Backend.CPU(),
                maxNumTokens = DEFAULT_MAX_TOKENS,
                cacheDir = cachePath,
            )
            Engine(cpuCfg).also {
                it.initialize()
                _runtimeStatus.value = LocalRuntimeStatus(
                    backend = LocalBackendStatus.CPU_FALLBACK,
                    fallbackReason = gpuError.message?.take(120) ?: "GPU delegate unavailable on this device",
                )
            }
        }

        if (gpuAttempt.isSuccess) {
            _runtimeStatus.value = LocalRuntimeStatus(backend = LocalBackendStatus.GPU)
        }

        activeEngine = initialized
        loadedModelPath = modelPath
        initialized
    }

    /**
     * Releases native LiteRT-LM weights immediately (called on `ComponentCallbacks2.onTrimMemory`
     * or when deleting an installed local model).
     */
    fun releaseEngine() {
        val toClose = activeEngine
        activeEngine = null
        loadedModelPath = null
        _runtimeStatus.value = LocalRuntimeStatus(backend = LocalBackendStatus.IDLE)
        runCatching { toClose?.close() }
    }

    companion object {
        private const val DEFAULT_MAX_TOKENS = 4096
    }
}
