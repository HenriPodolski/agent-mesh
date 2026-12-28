package com.webjected.agentmesh.data.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Immutable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.graphics.toColorInt
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.local.prefs.SettingsDataStore
import com.webjected.agentmesh.data.text.AppText
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

enum class BrowserControlMode {
    AGENT,
    USER_TAKEOVER,
    NEEDS_USER_ACTION,
}

enum class DomainApprovalDecision {
    ALLOW_ONCE,
    ALLOW_SESSION,
    DENY,
}

@Immutable
data class PendingDomainApproval(
    val requestId: String,
    val origin: String,
    val domain: String,
    val url: String,
)

@Immutable
data class BrowserSessionState(
    val isActive: Boolean = false,
    val isSheetVisible: Boolean = false,
    val currentUrl: String = "",
    val currentDomain: String = "",
    val pageTitle: String = "",
    val isLoading: Boolean = false,
    val loadProgress: Int = 0,
    val canGoBack: Boolean = false,
    val controlMode: BrowserControlMode = BrowserControlMode.AGENT,
    val statusDetail: String? = null,
    val stepCountThisTurn: Int = 0,
    val maxStepsThisTurn: Int = BrowserGuardrails.DEFAULT_MAX_BROWSER_STEPS,
    val pendingDomainApproval: PendingDomainApproval? = null,
)

/**
 * On-demand, visible, hardened Android [WebView] controller backing `mcp://device.browser`.
 *
 * Security invariants:
 * - Instantiates [WebView] lazily ONLY when a browser tool runs or the user opens the sheet.
 * - Never exposes `addJavascriptInterface`; all DOM operations run via ephemeral `evaluateJavascript`.
 * - Hardened `WebSettings` (no file/content access, no mixed content, Safe Browsing enabled).
 * - Enforces HTTPS-only navigation, per-domain approval, 10-step cap per user turn,
 *   CAPTCHA/login/password hard stops, and ephemeral cookies/storage by default on close.
 */
class DeviceBrowserController(
    private val appContext: Context,
    private val settingsDataStore: SettingsDataStore,
    private val json: Json,
) {
    private val operationMutex = Mutex()

    private var contextWrapper: MutableContextWrapper? = null
    private var webView: WebView? = null

    private val sessionAllowedOrigins: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    @Volatile
    private var activeOnceOrigin: String? = null

    @Volatile
    private var pageFinishedDeferred: CompletableDeferred<Unit>? = null

    @Volatile
    private var domainApprovalDeferred: CompletableDeferred<DomainApprovalDecision>? = null

    @Volatile
    private var resumeAgentDeferred: CompletableDeferred<Unit>? = null

    @Volatile
    private var isStoppedByUser: Boolean = false

    @Volatile
    private var needsUserActionThisTurn: Boolean = false

    @Volatile
    private var isIncognitoTurn: Boolean = false

    /** An Incognito turn used the browser and its cookies are not wiped yet. */
    @Volatile
    private var hasIncognitoData: Boolean = false

    private val _state = MutableStateFlow(BrowserSessionState())
    val state: StateFlow<BrowserSessionState> = _state.asStateFlow()

    /**
     * Resets the per-turn browser tool step counter at the beginning of each interactive user turn.
     */
    suspend fun resetTurnStepCounter(isIncognito: Boolean = false) {
        val maxSteps = settingsDataStore.settingsFlow.first().browserMaxSteps
            .coerceIn(1, 30)
        isStoppedByUser = false
        needsUserActionThisTurn = false
        isIncognitoTurn = isIncognito
        _state.update {
            it.copy(
                stepCountThisTurn = 0,
                maxStepsThisTurn = maxSteps,
            )
        }
    }

    fun openSheet() {
        _state.update { it.copy(isSheetVisible = true) }
    }

    fun hideSheet() {
        _state.update { it.copy(isSheetVisible = false) }
    }

    /**
     * Immediately pauses the agent tool loop and hands full touch control of the live WebView to the user.
     */
    fun takeOver() {
        if (resumeAgentDeferred == null || resumeAgentDeferred?.isCompleted == true) {
            resumeAgentDeferred = CompletableDeferred()
        }
        _state.update {
            it.copy(
                isSheetVisible = true,
                controlMode = BrowserControlMode.USER_TAKEOVER,
                statusDetail = null,
            )
        }
    }

    /**
     * Hands control back to the agent and resumes any suspended browser tool call.
     */
    fun resumeAgent() {
        _state.update {
            it.copy(
                controlMode = BrowserControlMode.AGENT,
                statusDetail = null,
            )
        }
        resumeAgentDeferred?.complete(Unit)
        resumeAgentDeferred = null
    }

    fun resolveDomainApproval(requestId: String, decision: DomainApprovalDecision) {
        val current = _state.value.pendingDomainApproval
        if (current != null && current.requestId == requestId) {
            domainApprovalDeferred?.complete(decision)
            domainApprovalDeferred = null
            _state.update { it.copy(pendingDomainApproval = null) }
        }
    }

    /**
     * Automatically closes the browser session when an assistant turn finishes unless the user
     * explicitly took over control or this turn paused on a CAPTCHA/login gate awaiting user action.
     */
    suspend fun finishTurnIfIdle() {
        val current = _state.value
        if (!shouldAutoCloseAfterTurn(current, needsUserActionThisTurn)) return
        closeSessionInternal(stoppedByUser = false)
    }

    /**
     * Aborts active tool work, destroys the WebView instance, and clears temporary session cache/cookies
     * (unless the user opted into keeping session cookies in Settings).
     */
    suspend fun stopAndClose() {
        closeSessionInternal(stoppedByUser = true)
    }

    /** Closes the session and removes all cookies and site data, whatever the "keep cookies" setting says. */
    suspend fun wipeBrowsingData() {
        closeSessionInternal(stoppedByUser = true)
        withContext(Dispatchers.Main) {
            CookieManager.getInstance().run {
                removeAllCookies(null)
                flush()
            }
            WebStorage.getInstance().deleteAllData()
        }
        hasIncognitoData = false
    }

    /** Leaves saved logins of normal chats alone unless an Incognito turn really used the browser. */
    suspend fun wipeIncognitoBrowsingData() {
        if (hasIncognitoData) wipeBrowsingData()
    }

    private suspend fun closeSessionInternal(stoppedByUser: Boolean) {
        if (stoppedByUser) {
            isStoppedByUser = true
        }
        needsUserActionThisTurn = false
        domainApprovalDeferred?.complete(DomainApprovalDecision.DENY)
        domainApprovalDeferred = null
        resumeAgentDeferred?.cancel()
        resumeAgentDeferred = null
        pageFinishedDeferred?.complete(Unit)
        pageFinishedDeferred = null

        val keepCookies = if (hasIncognitoData) {
            false
        } else {
            try {
                settingsDataStore.settingsFlow.first().browserPersistSessionCookies
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                false
            }
        }

        sessionAllowedOrigins.clear()
        activeOnceOrigin = null

        withContext(Dispatchers.Main) {
            webView?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.loadUrl("about:blank")
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    wv.clearHistory()
                    wv.clearCache(true)
                    wv.clearFormData()
                    wv.removeAllViews()
                    wv.destroy()
                }
            }
            webView = null
            contextWrapper = null

            if (!keepCookies) {
                runCatching {
                    val cm = CookieManager.getInstance()
                    cm.removeAllCookies(null)
                    cm.flush()
                }
                runCatching {
                    WebStorage.getInstance().deleteAllData()
                }
                hasIncognitoData = false
            }
        }

        val currentMax = _state.value.maxStepsThisTurn
        _state.value = BrowserSessionState(maxStepsThisTurn = currentMax)
    }

    /**
     * Attaches the live on-demand [WebView] to an [android.view.ViewGroup] inside the Compose sheet.
     * Re-uses the active session instance without reloading the page.
     */
    fun obtainWebViewForSheet(hostContext: Context, isDarkTheme: Boolean): WebView {
        val existing = webView
        if (existing != null) {
            contextWrapper?.baseContext = hostContext
            (existing.parent as? ViewGroup)?.removeView(existing)
            applyDarkModeStyling(existing, isDarkTheme)
            return existing
        }
        return createHardenedWebViewOnMain(hostContext, isDarkTheme)
    }

    fun detachWebViewFromSheet(wv: WebView) {
        (wv.parent as? ViewGroup)?.removeView(wv)
        contextWrapper?.baseContext = appContext
    }

    fun navigateBackInSheet(): Boolean {
        val wv = webView ?: return false
        return if (wv.canGoBack()) {
            wv.goBack()
            true
        } else {
            false
        }
    }

    fun reloadInSheet() {
        webView?.reload()
    }

    // -------------------------------------------------------------------------
    // MCP Tool Execution Entrypoint
    // -------------------------------------------------------------------------

    suspend fun executeBrowserTool(
        toolName: String,
        args: JsonObject,
    ): Pair<Boolean, String> = operationMutex.withLock {
        if (isStoppedByUser) {
            return@withLock true to buildJsonObject {
                put("status", "aborted")
                put("reason", "browser_closed_by_user")
                put("message", "The user stopped and closed the local browser session.")
            }.toString()
        }

        // Suspend cleanly if the user currently took over control
        awaitIfUserTakeover()
        if (isStoppedByUser) {
            return@withLock true to buildJsonObject {
                put("status", "aborted")
                put("reason", "browser_closed_by_user")
                put("message", "The user stopped and closed the local browser session.")
            }.toString()
        }

        val maxSteps = settingsDataStore.settingsFlow.first().browserMaxSteps.coerceIn(1, 30)
        val nextStep = _state.value.stepCountThisTurn + 1
        if (nextStep > maxSteps) {
            _state.update {
                it.copy(
                    maxStepsThisTurn = maxSteps,
                    statusDetail = AppText.get(R.string.browser_status_step_limit, maxSteps),
                )
            }
            return@withLock false to BrowserGuardrails.buildStepLimitJson(
                maxSteps = maxSteps,
                url = _state.value.currentUrl,
            )
        }
        _state.update {
            it.copy(
                stepCountThisTurn = nextStep,
                maxStepsThisTurn = maxSteps,
            )
        }

        return@withLock when (toolName) {
            "browser_open" -> {
                if (isIncognitoTurn) hasIncognitoData = true
                handleOpen(args)
            }
            "browser_read_dom" -> handleReadDom(args)
            "browser_click" -> handleClick(args)
            "browser_type" -> handleType(args)
            "browser_screenshot" -> handleScreenshot(args)
            else -> true to "Unknown browser tool: $toolName"
        }
    }

    private suspend fun awaitIfUserTakeover() {
        val gate = resumeAgentDeferred
        if (gate != null && !gate.isCompleted) {
            try {
                gate.await()
            } catch (_: CancellationException) {
                // Only swallow cancellation if it came from closing the browser session;
                // propagate if the calling turn coroutine itself was cancelled.
                currentCoroutineContext().ensureActive()
            }
        }
    }

    private suspend fun handleOpen(args: JsonObject): Pair<Boolean, String> {
        val rawUrl = args["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val validated = when (val result = BrowserGuardrails.validateOpenUrl(rawUrl)) {
            is UrlValidationResult.Invalid -> return true to result.reason
            is UrlValidationResult.Valid -> result
        }

        // Per-domain approval on first navigation to any untrusted origin
        if (validated.origin !in sessionAllowedOrigins) {
            val requestId = "dom_${System.currentTimeMillis()}"
            val deferred = CompletableDeferred<DomainApprovalDecision>()
            domainApprovalDeferred = deferred
            _state.update {
                it.copy(
                    isActive = true,
                    currentDomain = it.currentDomain.ifBlank { validated.domain },
                    statusDetail = AppText.get(R.string.browser_status_waiting, validated.domain),
                    pendingDomainApproval = PendingDomainApproval(
                        requestId = requestId,
                        origin = validated.origin,
                        domain = validated.domain,
                        url = validated.normalizedUrl,
                    ),
                )
            }
            val decision = try {
                deferred.await()
            } finally {
                domainApprovalDeferred = null
                _state.update { it.copy(pendingDomainApproval = null) }
            }

            when (decision) {
                DomainApprovalDecision.DENY -> {
                    _state.update {
                        if (webView == null) {
                            BrowserSessionState(maxStepsThisTurn = it.maxStepsThisTurn)
                        } else {
                            it.copy(statusDetail = AppText.get(R.string.browser_status_denied, validated.domain))
                        }
                    }
                    return true to buildJsonObject {
                        put("status", "denied")
                        put("reason", "domain_permission_denied")
                        put("url", validated.normalizedUrl)
                        put("message", "User denied browser navigation to ${validated.origin}.")
                    }.toString()
                }
                DomainApprovalDecision.ALLOW_SESSION -> {
                    sessionAllowedOrigins += validated.origin
                    activeOnceOrigin = validated.origin
                }
                DomainApprovalDecision.ALLOW_ONCE -> {
                    activeOnceOrigin = validated.origin
                }
            }
        } else {
            activeOnceOrigin = validated.origin
        }

        val loadWaiter = CompletableDeferred<Unit>()
        pageFinishedDeferred = loadWaiter

        withContext(Dispatchers.Main) {
            val wv = webView ?: createHardenedWebViewOnMain(appContext, isDarkTheme = false)
            _state.update {
                it.copy(
                    isActive = true,
                    currentUrl = validated.normalizedUrl,
                    currentDomain = validated.domain,
                    isLoading = true,
                    controlMode = BrowserControlMode.AGENT,
                    statusDetail = AppText.get(R.string.browser_status_loading, validated.domain),
                )
            }
            wv.loadUrl(validated.normalizedUrl)
        }

        // Wait up to 12 seconds for initial page load + brief JS hydration settle
        withTimeoutOrNull(12_000L) { loadWaiter.await() }
        delay(350L)

        val (finalUrl, finalTitle) = readCurrentUrlAndTitle()
        val gateReason = inspectPageForAuthOrCaptcha(finalUrl, finalTitle)
        if (gateReason != null) {
            triggerNeedsUserAction(gateReason)
            return false to BrowserGuardrails.buildUserActionRequiredJson(finalUrl, gateReason)
        }

        _state.update {
            it.copy(
                currentUrl = finalUrl,
                currentDomain = BrowserGuardrails.extractDomain(finalUrl).ifBlank { validated.domain },
                pageTitle = finalTitle,
                isLoading = false,
                statusDetail = null,
            )
        }

        return false to buildJsonObject {
            put("url", finalUrl)
            put("title", finalTitle)
            put("status", "loaded")
        }.toString()
    }

    private suspend fun handleReadDom(args: JsonObject): Pair<Boolean, String> {
        if (webView == null) {
            return true to "No active browser page. Call browser_open(url) first."
        }
        val maxChars = (args["maxChars"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: BrowserGuardrails.DEFAULT_MAX_DOM_CHARS)
            .coerceIn(500, BrowserGuardrails.MAX_ALLOWED_DOM_CHARS)

        val rawEval = evaluateJsOnMain(buildDomExtractionJs(maxChars))
            ?: return true to "Failed to extract DOM snapshot from the active page."

        val parsed = runCatching { json.parseToJsonElement(rawEval).jsonObject }.getOrNull()
            ?: return true to "Malformed DOM extraction payload."

        val url = parsed["url"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { _state.value.currentUrl }
        val title = parsed["title"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { _state.value.pageTitle }
        val snapshot = parsed["snapshot"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val hasPassword = parsed["hasPassword"]?.jsonPrimitive?.booleanOrNull == true
        val hasCaptcha = parsed["hasCaptcha"]?.jsonPrimitive?.booleanOrNull == true

        val gateReason = BrowserGuardrails.detectAuthOrCaptchaGate(
            url = url,
            title = title,
            visibleTextSample = snapshot.take(2_000),
            hasPasswordInput = hasPassword,
            hasCaptchaWidget = hasCaptcha,
        )
        if (gateReason != null) {
            triggerNeedsUserAction(gateReason)
            return false to BrowserGuardrails.buildUserActionRequiredJson(url, gateReason)
        }

        _state.update {
            it.copy(
                currentUrl = url,
                currentDomain = BrowserGuardrails.extractDomain(url).ifBlank { it.currentDomain },
                pageTitle = title,
            )
        }

        return false to buildJsonObject {
            put("url", url)
            put("title", title)
            put("snapshot", snapshot)
        }.toString()
    }

    private suspend fun handleClick(args: JsonObject): Pair<Boolean, String> {
        if (webView == null) {
            return true to "No active browser page. Call browser_open(url) first."
        }
        val ref = args["ref"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (ref.isBlank() || !REF_PATTERN.matches(ref)) {
            return true to "Invalid or missing element ref '$ref'. Call browser_read_dom first to obtain refs like 'e1'."
        }

        val loadWaiter = CompletableDeferred<Unit>()
        pageFinishedDeferred = loadWaiter

        val rawEval = evaluateJsOnMain(buildClickJs(ref))
            ?: return true to "Failed to execute click on ref '$ref'."

        val parsed = runCatching { json.parseToJsonElement(rawEval).jsonObject }.getOrNull()
        val ok = parsed?.get("ok")?.jsonPrimitive?.booleanOrNull == true
        if (!ok) {
            val err = parsed?.get("error")?.jsonPrimitive?.contentOrNull
                ?: "Element '$ref' was not found. Call browser_read_dom to refresh refs."
            return true to err
        }

        // Wait briefly in case clicking triggered navigation or dynamic UI update
        withTimeoutOrNull(3_500L) { loadWaiter.await() }
        delay(350L)

        val (finalUrl, finalTitle) = readCurrentUrlAndTitle()
        val gateReason = inspectPageForAuthOrCaptcha(finalUrl, finalTitle)
        if (gateReason != null) {
            triggerNeedsUserAction(gateReason)
            return false to BrowserGuardrails.buildUserActionRequiredJson(finalUrl, gateReason)
        }

        _state.update {
            it.copy(
                currentUrl = finalUrl,
                currentDomain = BrowserGuardrails.extractDomain(finalUrl).ifBlank { it.currentDomain },
                pageTitle = finalTitle,
            )
        }

        return false to buildJsonObject {
            put("url", finalUrl)
            put("title", finalTitle)
            put("status", "clicked")
        }.toString()
    }

    private suspend fun handleType(args: JsonObject): Pair<Boolean, String> {
        if (webView == null) {
            return true to "No active browser page. Call browser_open(url) first."
        }
        val ref = args["ref"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (ref.isBlank() || !REF_PATTERN.matches(ref)) {
            return true to "Invalid or missing element ref '$ref'. Call browser_read_dom first."
        }
        val text = args["text"]?.jsonPrimitive?.contentOrNull
            ?: return true to "Missing required argument: 'text'."
        val submit = args["submit"]?.jsonPrimitive?.booleanOrNull == true

        // 1. Inspect field metadata BEFORE typing to strictly block password/payment/OTP inputs
        val metaRaw = evaluateJsOnMain(buildInspectInputJs(ref))
            ?: return true to "Could not inspect input element '$ref'."
        val meta = runCatching { json.parseToJsonElement(metaRaw).jsonObject }.getOrNull()
            ?: return true to "Malformed element inspection result."
        if (meta["found"]?.jsonPrimitive?.booleanOrNull != true) {
            return true to "Input element '$ref' was not found. Call browser_read_dom to refresh refs."
        }

        val isSensitive = BrowserGuardrails.isSensitiveInputField(
            inputType = meta["type"]?.jsonPrimitive?.contentOrNull,
            autocomplete = meta["autocomplete"]?.jsonPrimitive?.contentOrNull,
            name = meta["name"]?.jsonPrimitive?.contentOrNull,
            id = meta["id"]?.jsonPrimitive?.contentOrNull,
            placeholder = meta["placeholder"]?.jsonPrimitive?.contentOrNull,
            ariaLabel = meta["ariaLabel"]?.jsonPrimitive?.contentOrNull,
        )
        val (currentUrl, _) = readCurrentUrlAndTitle()
        if (isSensitive) {
            val reason = "Blocked typing into sensitive password/payment/verification field ($ref)"
            triggerNeedsUserAction(AppText.get(R.string.browser_status_sensitive_field))
            return false to BrowserGuardrails.buildUserActionRequiredJson(currentUrl, reason)
        }

        val loadWaiter = if (submit) CompletableDeferred<Unit>().also { pageFinishedDeferred = it } else null
        val typeRaw = evaluateJsOnMain(buildTypeJs(ref, text, submit))
            ?: return true to "Failed to type into element '$ref'."
        val typeRes = runCatching { json.parseToJsonElement(typeRaw).jsonObject }.getOrNull()
        if (typeRes?.get("ok")?.jsonPrimitive?.booleanOrNull != true) {
            val err = typeRes?.get("error")?.jsonPrimitive?.contentOrNull
                ?: "Could not type into element '$ref'."
            return true to err
        }

        if (loadWaiter != null) {
            withTimeoutOrNull(4_000L) { loadWaiter.await() }
        }
        delay(250L)

        val (finalUrl, finalTitle) = readCurrentUrlAndTitle()
        val gateReason = inspectPageForAuthOrCaptcha(finalUrl, finalTitle)
        if (gateReason != null) {
            triggerNeedsUserAction(gateReason)
            return false to BrowserGuardrails.buildUserActionRequiredJson(finalUrl, gateReason)
        }

        return false to buildJsonObject {
            put("url", finalUrl)
            put("title", finalTitle)
            put("status", if (submit) "typed_and_submitted" else "typed")
        }.toString()
    }

    private suspend fun handleScreenshot(args: JsonObject): Pair<Boolean, String> {
        val wv = webView ?: return true to "No active browser page. Call browser_open(url) first."
        val fullPage = args["fullPage"]?.jsonPrimitive?.booleanOrNull == true

        val rawBitmap = withContext(Dispatchers.Main) {
            if (wv.width <= 0 || wv.height <= 0) {
                val targetW = appContext.resources.displayMetrics.widthPixels.coerceIn(720, 1080)
                val targetH = appContext.resources.displayMetrics.heightPixels.coerceIn(1280, 1920)
                wv.measure(
                    View.MeasureSpec.makeMeasureSpec(targetW, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(targetH, View.MeasureSpec.EXACTLY),
                )
                wv.layout(0, 0, targetW, targetH)
            }
            val captureW = wv.width.coerceAtLeast(360)
            val contentH = (wv.contentHeight * wv.resources.displayMetrics.density).toInt()
            val captureH = if (fullPage && contentH > wv.height) {
                contentH.coerceAtMost(wv.height * 2)
            } else {
                wv.height.coerceAtLeast(640)
            }

            val bmp = createBitmap(captureW, captureH)
            val canvas = Canvas(bmp)
            wv.draw(canvas)
            bmp
        }

        val encoded = withContext(Dispatchers.Default) {
            val captureW = rawBitmap.width
            val captureH = rawBitmap.height
            val maxDim = 1024
            val scaled = if (captureW > maxDim || captureH > maxDim) {
                val ratio = minOf(maxDim.toFloat() / captureW, maxDim.toFloat() / captureH)
                val newW = (captureW * ratio).toInt().coerceAtLeast(1)
                val newH = (captureH * ratio).toInt().coerceAtLeast(1)
                rawBitmap.scale(newW, newH).also {
                    if (it !== rawBitmap) rawBitmap.recycle()
                }
            } else {
                rawBitmap
            }

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 70, out)
            scaled.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }

        return false to buildJsonObject {
            put("mimeType", "image/jpeg")
            put("base64", encoded)
        }.toString()
    }

    // -------------------------------------------------------------------------
    // Hardened WebView Construction & Helpers
    // -------------------------------------------------------------------------

    @SuppressLint("SetJavaScriptEnabled")
    private fun createHardenedWebViewOnMain(hostContext: Context, isDarkTheme: Boolean): WebView {
        val wrapper = MutableContextWrapper(hostContext)
        contextWrapper = wrapper

        val wv = WebView(wrapper).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                // Mandatory Section 4 Hardened Baseline
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                safeBrowsingEnabled = true
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                @Suppress("DEPRECATION")
                databaseEnabled = false
                setGeolocationEnabled(false)
                builtInZoomControls = true
                displayZoomControls = false
                loadWithOverviewMode = true
                useWideViewPort = true
            }

            applyDarkModeStyling(this, isDarkTheme)

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    val target = request?.url?.toString()
                    if (!BrowserGuardrails.isAllowedWebViewSubresource(target)) {
                        return WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            403,
                            "Blocked",
                            emptyMap(),
                            ByteArrayInputStream(ByteArray(0)),
                        )
                    }
                    return null
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val target = request?.url?.toString().orEmpty()
                    if (!BrowserGuardrails.isAllowedWebViewNavigation(target)) {
                        _state.update {
                            it.copy(statusDetail = AppText.get(R.string.browser_status_blocked_link))
                        }
                        return true
                    }

                    // In AGENT mode, block silent cross-origin redirects to unapproved origins
                    if (_state.value.controlMode == BrowserControlMode.AGENT && request?.isForMainFrame == true) {
                        val origin = BrowserGuardrails.extractOrigin(target)
                        if (origin != null &&
                            origin !in sessionAllowedOrigins &&
                            origin != activeOnceOrigin
                        ) {
                            _state.update {
                                it.copy(
                                    statusDetail = AppText.get(R.string.browser_status_blocked_redirect, BrowserGuardrails.extractDomain(target)),
                                )
                            }
                            return true
                        }
                    }
                    return false
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    val safeUrl = url.orEmpty()
                    if (safeUrl == "about:blank") return
                    _state.update {
                        it.copy(
                            currentUrl = safeUrl,
                            currentDomain = BrowserGuardrails.extractDomain(safeUrl).ifBlank { it.currentDomain },
                            isLoading = true,
                            canGoBack = view?.canGoBack() == true,
                        )
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    val safeUrl = url.orEmpty()
                    if (safeUrl != "about:blank") {
                        _state.update {
                            it.copy(
                                currentUrl = safeUrl.ifBlank { it.currentUrl },
                                currentDomain = BrowserGuardrails.extractDomain(safeUrl).ifBlank { it.currentDomain },
                                pageTitle = view?.title.orEmpty().ifBlank { it.pageTitle },
                                isLoading = false,
                                loadProgress = 100,
                                canGoBack = view?.canGoBack() == true,
                            )
                        }
                    }
                    pageFinishedDeferred?.complete(Unit)
                    pageFinishedDeferred = null
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    _state.update { it.copy(loadProgress = newProgress) }
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) {
                        _state.update { it.copy(pageTitle = title) }
                    }
                }
            }
        }

        webView = wv
        return wv
    }

    private fun applyDarkModeStyling(wv: WebView, isDarkTheme: Boolean) {
        wv.setBackgroundColor(if (isDarkTheme) "#111316".toColorInt() else "#F8F9FA".toColorInt())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { wv.settings.isAlgorithmicDarkeningAllowed = isDarkTheme }
        }
    }

    /** [detail] is shown to the user; without it the sheet shows its default login/CAPTCHA hint. */
    private fun triggerNeedsUserAction(detail: String? = null) {
        needsUserActionThisTurn = true
        _state.update {
            it.copy(
                isActive = true,
                isSheetVisible = true,
                controlMode = BrowserControlMode.NEEDS_USER_ACTION,
                statusDetail = detail,
            )
        }
    }

    private suspend fun readCurrentUrlAndTitle(): Pair<String, String> = withContext(Dispatchers.Main) {
        val wv = webView
        val url = wv?.url.orEmpty().ifBlank { _state.value.currentUrl }
        val title = wv?.title.orEmpty().ifBlank { _state.value.pageTitle }
        url to title
    }

    private suspend fun inspectPageForAuthOrCaptcha(url: String, title: String): String? {
        val raw = evaluateJsOnMain(GATE_CHECK_JS) ?: return null
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val hasPassword = obj["hasPassword"]?.jsonPrimitive?.booleanOrNull == true
        val hasCaptcha = obj["hasCaptcha"]?.jsonPrimitive?.booleanOrNull == true
        val sampleText = obj["sample"]?.jsonPrimitive?.contentOrNull.orEmpty()
        return BrowserGuardrails.detectAuthOrCaptchaGate(
            url = url,
            title = title,
            visibleTextSample = sampleText,
            hasPasswordInput = hasPassword,
            hasCaptchaWidget = hasCaptcha,
        )
    }

    private suspend fun evaluateJsOnMain(script: String): String? = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext null
        withTimeoutOrNull(6_000L) {
            suspendCancellableCoroutine { cont ->
                wv.evaluateJavascript(script) { rawResult ->
                    if (!cont.isActive) return@evaluateJavascript
                    val decoded = decodeJsEvalResult(rawResult)
                    cont.resume(decoded)
                }
            }
        }
    }

    /**
     * `WebView.evaluateJavascript` returns JSON-encoded strings (wrapped in quotes with escaped inner quotes)
     * or `"null"`. This safely unwraps the string payload.
     */
    private fun decodeJsEvalResult(raw: String?): String? {
        if (raw == null || raw == "null") return null
        return runCatching {
            val elem = json.parseToJsonElement(raw)
            elem.jsonPrimitive.contentOrNull ?: raw
        }.getOrDefault(raw)
    }

    private fun buildDomExtractionJs(maxChars: Int): String = """
        (function() {
          try {
            var isVis = function(el) {
              if (!el) return false;
              var s = window.getComputedStyle(el);
              if (!s || s.display === 'none' || s.visibility === 'hidden' || s.opacity === '0') return false;
              var r = el.getBoundingClientRect();
              return r.width > 0 && r.height > 0;
            };
            var hasCaptcha = !!(
              document.querySelector('iframe[src*="recaptcha"],iframe[src*="hcaptcha"],iframe[src*="turnstile"],iframe[src*="arkose"],.g-recaptcha,.h-captcha,.cf-turnstile,#challenge-running,[data-sitekey]')
            );
            var hasPassword = false;
            var pwInputs = document.querySelectorAll('input[type="password"]');
            for (var p = 0; p < pwInputs.length; p++) {
              if (isVis(pwInputs[p])) { hasPassword = true; break; }
            }
            var refs = [];
            var selector = 'a[href],button,input,textarea,select,[role="button"],[role="link"],[role="textbox"],[contenteditable="true"]';
            var nodes = document.querySelectorAll(selector);
            var counter = 0;
            for (var i = 0; i < nodes.length && counter < 120; i++) {
              var el = nodes[i];
              if (!isVis(el)) continue;
              counter++;
              var ref = 'e' + counter;
              el.setAttribute('data-am-ref', ref);
              var tag = (el.tagName || '').toLowerCase();
              var type = (el.getAttribute('type') || '').toLowerCase();
              var label = (el.getAttribute('aria-label') || el.getAttribute('placeholder') || el.innerText || el.value || '').replace(/\s+/g, ' ').trim().slice(0, 80);
              if (type === 'password') label = '[SENSITIVE PASSWORD FIELD]';
              var desc = '[' + ref + '] ' + tag + (type ? '(' + type + ')' : '') + (label ? ' "' + label + '"' : '');
              refs.push(desc);
            }
            var bodyText = (document.body && document.body.innerText ? document.body.innerText : '').replace(/[ \t]+/g, ' ').replace(/\n{3,}/g, '\n\n').trim();
            var header = 'INTERACTIVE ELEMENTS:\n' + refs.join('\n') + '\n\nPAGE TEXT:\n';
            var budget = Math.max(200, $maxChars - header.length);
            var snapshot = (header + bodyText.slice(0, budget)).slice(0, $maxChars);
            return JSON.stringify({
              url: window.location.href || '',
              title: document.title || '',
              hasPassword: hasPassword,
              hasCaptcha: hasCaptcha,
              snapshot: snapshot
            });
          } catch (e) {
            return JSON.stringify({ url: window.location.href || '', title: document.title || '', hasPassword: false, hasCaptcha: false, snapshot: 'DOM extraction error: ' + e });
          }
        })();
    """.trimIndent()

    private fun buildClickJs(ref: String): String = """
        (function() {
          try {
            var el = document.querySelector('[data-am-ref="$ref"]');
            if (!el) return JSON.stringify({ ok: false, error: 'Element $ref not found. Call browser_read_dom to refresh refs.' });
            el.scrollIntoView({ behavior: 'instant', block: 'center' });
            el.focus();
            el.click();
            return JSON.stringify({ ok: true });
          } catch (e) {
            return JSON.stringify({ ok: false, error: String(e) });
          }
        })();
    """.trimIndent()

    private fun buildInspectInputJs(ref: String): String = """
        (function() {
          try {
            var el = document.querySelector('[data-am-ref="$ref"]');
            if (!el) return JSON.stringify({ found: false });
            return JSON.stringify({
              found: true,
              tag: (el.tagName || '').toLowerCase(),
              type: (el.getAttribute('type') || '').toLowerCase(),
              autocomplete: el.getAttribute('autocomplete') || '',
              name: el.getAttribute('name') || '',
              id: el.getAttribute('id') || '',
              placeholder: el.getAttribute('placeholder') || '',
              ariaLabel: el.getAttribute('aria-label') || ''
            });
          } catch (e) {
            return JSON.stringify({ found: false });
          }
        })();
    """.trimIndent()

    private fun buildTypeJs(ref: String, text: String, submit: Boolean): String {
        val escapedText = json.encodeToString(kotlinx.serialization.serializer<String>(), text)
        return """
            (function() {
              try {
                var el = document.querySelector('[data-am-ref="$ref"]');
                if (!el) return JSON.stringify({ ok: false, error: 'Element $ref not found.' });
                el.scrollIntoView({ behavior: 'instant', block: 'center' });
                el.focus();
                var val = $escapedText;
                if (el.isContentEditable) {
                  el.textContent = val;
                } else {
                  var proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
                  var setter = Object.getOwnPropertyDescriptor(proto, 'value');
                  if (setter && setter.set) { setter.set.call(el, val); } else { el.value = val; }
                }
                el.dispatchEvent(new Event('input', { bubbles: true }));
                el.dispatchEvent(new Event('change', { bubbles: true }));
                if ($submit) {
                  if (el.form && typeof el.form.requestSubmit === 'function') {
                    el.form.requestSubmit();
                  } else if (el.form) {
                    el.form.submit();
                  } else {
                    el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true }));
                    el.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true }));
                  }
                }
                return JSON.stringify({ ok: true });
              } catch (e) {
                return JSON.stringify({ ok: false, error: String(e) });
              }
            })();
        """.trimIndent()
    }

    companion object {
        internal fun shouldAutoCloseAfterTurn(
            state: BrowserSessionState,
            needsUserActionThisTurn: Boolean,
        ): Boolean {
            if (!state.isActive) return false
            if (state.controlMode == BrowserControlMode.USER_TAKEOVER) return false
            if (state.controlMode == BrowserControlMode.NEEDS_USER_ACTION && needsUserActionThisTurn) {
                return false
            }
            return true
        }

        private val REF_PATTERN = Regex("^e\\d{1,4}$")

        val GATE_CHECK_JS = """
            (function() {
              try {
                var isVis = function(el) {
                  if (!el) return false;
                  var s = window.getComputedStyle(el);
                  if (!s || s.display === 'none' || s.visibility === 'hidden' || s.opacity === '0') return false;
                  var r = el.getBoundingClientRect();
                  return r.width > 0 && r.height > 0;
                };
                var hasCaptcha = !!(
                  document.querySelector('iframe[src*="recaptcha"],iframe[src*="hcaptcha"],iframe[src*="turnstile"],iframe[src*="arkose"],.g-recaptcha,.h-captcha,.cf-turnstile,#challenge-running,[data-sitekey]')
                );
                var hasPassword = false;
                var pw = document.querySelectorAll('input[type="password"]');
                for (var i = 0; i < pw.length; i++) {
                  if (isVis(pw[i])) { hasPassword = true; break; }
                }
                var sample = (document.body && document.body.innerText ? document.body.innerText : '').slice(0, 1200);
                return JSON.stringify({ hasPassword: hasPassword, hasCaptcha: hasCaptcha, sample: sample });
              } catch (e) {
                return JSON.stringify({ hasPassword: false, hasCaptcha: false, sample: '' });
              }
            })();
        """.trimIndent()
    }
}
