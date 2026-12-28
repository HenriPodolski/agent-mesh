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
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.remote.llm.LlmRequest
import com.webjected.agentmesh.data.remote.llm.LlmStreamEvent
import com.webjected.agentmesh.data.text.AppText
import com.webjected.agentmesh.data.model.ErrorActionType
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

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
 * CPU fallback, and exposes [releaseEngine] for `ComponentCallbacks2.onTrimMemory` so an idle
 * engine does not make the app a target for Android's LMKD.
 */
class LiteRtLmClient(
    private val context: Context,
    private val memoryMonitor: DeviceMemoryMonitor,
) {
    private val engineMutex = Mutex()
    @Volatile
    private var loadedModelPath: String? = null
    @Volatile
    private var loadedMaxNumTokens: Int = DeviceMemoryMonitor.RECOMMENDED_MAX_TOKENS
    @Volatile
    private var activeEngine: Engine? = null
    @Volatile
    private var releaseRequested: Boolean = false

    private val _runtimeStatus = MutableStateFlow(LocalRuntimeStatus())
    val runtimeStatus: StateFlow<LocalRuntimeStatus> = _runtimeStatus.asStateFlow()

    fun streamChat(
        request: LlmRequest,
        modelFilePath: String,
        requiredRamGb: Float = DEFAULT_REQUIRED_RAM_GB,
    ): Flow<LlmStreamEvent> = callbackFlow {
        // Held for the whole generation: closing or swapping the native engine mid-inference crashes.
        engineMutex.lock()
        try {
            generate(request, modelFilePath, requiredRamGb)
        } finally {
            engineMutex.unlock()
            if (releaseRequested) releaseEngine()
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun ProducerScope<LlmStreamEvent>.generate(
        request: LlmRequest,
        modelFilePath: String,
        requiredRamGb: Float,
    ) {
        val file = File(modelFilePath)
        if (modelFilePath.isBlank() || !file.exists() || !file.isFile) {
            trySend(
                LlmStreamEvent.Error(
                    message = AppText.get(R.string.chat_error_local_not_installed),
                    actionType = ErrorActionType.OPEN_LOCAL_MODELS,
                ),
            )
            close()
            return
        }

        // A loaded model already occupies its RAM, so checking free RAM again would reject every
        // follow-up message. A different loaded model is about to be replaced, so free it first.
        val isLoaded = isModelLoaded(file.absolutePath)
        if (!isLoaded) closeEngine()

        val mem = memoryMonitor.snapshot()
        val compatibility = DeviceMemoryMonitor.classifyCompatibility(
            requiredRamGb = requiredRamGb,
            availableRamGb = mem.availableRamGb,
            totalRamGb = mem.totalRamGb,
        )
        if (!isLoaded && (mem.isLowMemory || compatibility == RamCompatibility.INSUFFICIENT)) {
            trySend(
                LlmStreamEvent.Error(
                    message = context.getString(
                        R.string.local_model_error_insufficient_ram,
                        "%.1f".format(requiredRamGb),
                        "%.1f".format(mem.availableRamGb),
                        "%.1f".format(mem.totalRamGb),
                    ),
                    actionType = ErrorActionType.OPEN_MODEL_SELECTOR,
                    retryable = false,
                ),
            )
            close()
            return
        }

        val maxNumTokens = if (isLoaded) {
            loadedMaxNumTokens
        } else {
            DeviceMemoryMonitor.maxTokensFor(compatibility)
        }

        val engine = try {
            getOrLoadEngine(file.absolutePath, maxNumTokens)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: OutOfMemoryError) {
            releaseRequested = true
            trySend(
                LlmStreamEvent.Error(
                    message = context.getString(R.string.local_model_error_oom),
                    actionType = ErrorActionType.OPEN_MODEL_SELECTOR,
                    retryable = false,
                ),
            )
            close()
            return
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            trySend(
                LlmStreamEvent.Error(
                    message = AppText.get(R.string.local_model_error_load, t.message ?: t::class.simpleName.orEmpty()),
                    retryable = false,
                ),
            )
            close()
            return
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
            return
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
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            trySend(
                LlmStreamEvent.Error(
                    message = AppText.get(R.string.local_model_error_run, t.message ?: t::class.simpleName.orEmpty()),
                ),
            )
            close()
            return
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
                            if (throwable is OutOfMemoryError) {
                                releaseRequested = true
                                trySend(
                                    LlmStreamEvent.Error(
                                        message = context.getString(R.string.local_model_error_oom),
                                        actionType = ErrorActionType.OPEN_MODEL_SELECTOR,
                                        retryable = false,
                                    ),
                                )
                            } else {
                                trySend(
                                    LlmStreamEvent.Error(
                                        message = AppText.get(R.string.local_model_error_run, throwable.message ?: throwable::class.simpleName.orEmpty()),
                                        retryable = true,
                                    ),
                                )
                            }
                        }
                        close()
                    }
                },
            )
        } catch (_: OutOfMemoryError) {
            runCatching { conversation.close() }
            releaseRequested = true
            trySend(
                LlmStreamEvent.Error(
                    message = context.getString(R.string.local_model_error_oom),
                    actionType = ErrorActionType.OPEN_MODEL_SELECTOR,
                    retryable = false,
                ),
            )
            close()
            return
        } catch (ce: CancellationException) {
            runCatching { conversation.close() }
            throw ce
        } catch (t: Throwable) {
            runCatching { conversation.close() }
            trySend(
                LlmStreamEvent.Error(
                    message = AppText.get(R.string.local_model_error_run, t.message ?: t::class.simpleName.orEmpty()),
                ),
            )
            close()
            return
        }

        awaitClose {
            runCatching { conversation.cancelProcess() }
            runCatching { conversation.close() }
        }
    }

    /** Must only be called while [engineMutex] is held. */
    private fun getOrLoadEngine(
        modelPath: String,
        maxNumTokens: Int,
    ): Engine {
        val current = activeEngine
        if (
            current != null &&
            loadedModelPath == modelPath &&
            loadedMaxNumTokens == maxNumTokens &&
            current.isInitialized()
        ) {
            return current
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
                maxNumTokens = maxNumTokens,
                cacheDir = cachePath,
            )
            Engine(cfg).also { it.initialize() }
        }

        val initialized = gpuAttempt.getOrElse { gpuError ->
            if (gpuError is OutOfMemoryError) throw gpuError
            val cpuCfg = EngineConfig(
                modelPath = modelPath,
                backend = Backend.CPU(),
                maxNumTokens = maxNumTokens,
                cacheDir = cachePath,
            )
            Engine(cpuCfg).also {
                it.initialize()
                _runtimeStatus.value = LocalRuntimeStatus(
                    backend = LocalBackendStatus.CPU_FALLBACK,
                    fallbackReason = gpuError.message?.take(120) ?: AppText.get(R.string.local_models_cpu_fallback_default),
                )
            }
        }

        if (gpuAttempt.isSuccess) {
            _runtimeStatus.value = LocalRuntimeStatus(backend = LocalBackendStatus.GPU)
        }

        activeEngine = initialized
        loadedModelPath = modelPath
        loadedMaxNumTokens = maxNumTokens
        return initialized
    }

    fun isModelLoaded(modelPath: String?): Boolean =
        modelPath != null && loadedModelPath == modelPath && activeEngine != null

    private val teardownScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Requests asynchronous release of native LiteRT-LM resources on `Dispatchers.IO` so UI
     * callbacks like `Application.onTrimMemory` never block the Main thread.
     */
    fun releaseEngineAsync() {
        releaseRequested = true
        teardownScope.launch {
            releaseEngine()
        }
    }

    /**
     * Releases the native LiteRT-LM weights: right away when idle, otherwise as soon as the running
     * reply has finished. Safe to call from any thread.
     */
    fun releaseEngine() {
        // Set before tryLock so a generation ending at this moment still sees the request.
        releaseRequested = true
        if (!engineMutex.tryLock()) return
        try {
            releaseRequested = false
            closeEngine()
        } finally {
            engineMutex.unlock()
        }
    }

    /** Must only be called while [engineMutex] is held. */
    private fun closeEngine() {
        val toClose = activeEngine
        activeEngine = null
        loadedModelPath = null
        _runtimeStatus.value = LocalRuntimeStatus(backend = LocalBackendStatus.IDLE)
        runCatching { toClose?.close() }
    }

    companion object {
        private const val DEFAULT_REQUIRED_RAM_GB = 1.5f
    }
}
