package com.webjected.agentmesh

import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.LocaleList
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.webjected.agentmesh.data.browser.BrowserControlMode
import com.webjected.agentmesh.data.browser.BrowserSessionState
import com.webjected.agentmesh.data.browser.DeviceBrowserController
import com.webjected.agentmesh.data.browser.PendingDomainApproval
import com.webjected.agentmesh.data.local.prefs.SettingsDataStore
import com.webjected.agentmesh.data.mcp.LocalMcpToolProvider
import com.webjected.agentmesh.data.mcp.PendingToolApproval
import com.webjected.agentmesh.data.text.AppText
import com.webjected.agentmesh.ui.AgentMeshShell
import com.webjected.agentmesh.ui.model.AppDestination
import com.webjected.agentmesh.ui.model.AppUiState
import com.webjected.agentmesh.ui.model.ByokProviderUi
import com.webjected.agentmesh.ui.model.ChatMessageUi
import com.webjected.agentmesh.ui.model.ChatThreadUi
import com.webjected.agentmesh.ui.model.McpPermissionMode
import com.webjected.agentmesh.ui.model.McpServerUi
import com.webjected.agentmesh.ui.model.MessageRole
import com.webjected.agentmesh.ui.model.ModelOptionUi
import com.webjected.agentmesh.ui.model.ModelRuntime
import com.webjected.agentmesh.ui.model.ScheduledTaskUi
import com.webjected.agentmesh.ui.model.TaskRunLogUi
import com.webjected.agentmesh.ui.model.TaskToolTraceUi
import com.webjected.agentmesh.ui.model.ThreadGroup
import com.webjected.agentmesh.ui.model.ToolCallStatus
import com.webjected.agentmesh.ui.model.ToolCallUi
import com.webjected.agentmesh.ui.theme.AgentMeshTheme
import com.webjected.agentmesh.data.model.ThemeMode
import kotlinx.serialization.json.Json
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Generates real, localized Play Store captures (`01.png`–`08.png`) for all 12 locales using the
 * actual Jetpack Compose app UI and WebView.
 *
 * Skipped during normal instrumented test runs; invoke explicitly with:
 * `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.webjected.agentmesh.StoreScreenshotCaptureTest -Pandroid.testInstrumentationRunnerArguments.captureStoreScreenshots=true`
 */
@RunWith(AndroidJUnit4::class)
class StoreScreenshotCaptureTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun captureAllLocalizedStoreScreenshots() {
        val args = InstrumentationRegistry.getArguments()
        Assume.assumeTrue(
            "Pass -Pandroid.testInstrumentationRunnerArguments.captureStoreScreenshots=true to run",
            args.getString("captureStoreScreenshots") == "true",
        )
        val filterLocale = args.getString("captureLocale")?.takeIf { it.isNotBlank() }

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val appContext = instrumentation.targetContext.applicationContext
        val rootOutDir = File(appContext.getExternalFilesDir(null), "store_captures").apply {
            if (filterLocale == null) deleteRecursively()
            mkdirs()
        }

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            )
        }

        val browserController = DeviceBrowserController(
            appContext = appContext,
            settingsDataStore = SettingsDataStore(appContext),
            json = Json { ignoreUnknownKeys = true },
        )

        val activeFrameKey = mutableStateOf("init")
        val activeLocaleTag = mutableStateOf("en-US")
        val activeState = mutableStateOf(AppUiState(themeMode = ThemeMode.DARK))

        composeRule.setContent {
            val frameKey = activeFrameKey.value
            val localeTag = activeLocaleTag.value
            val uiState = activeState.value
            val baseContext = LocalContext.current
            val baseConfig = LocalConfiguration.current
            val localizedConfig = remember(localeTag, baseConfig) {
                Configuration(baseConfig).apply {
                    val locale = Locale.forLanguageTag(localeTag)
                    setLocale(locale)
                    setLocales(LocaleList(locale))
                }
            }
            val localizedContext = remember(localeTag, localizedConfig) {
                baseContext.createConfigurationContext(localizedConfig)
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedConfig,
                LocalResources provides localizedContext.resources,
            ) {
                key(frameKey) {
                    AgentMeshTheme(
                        themeMode = ThemeMode.DARK,
                        dynamicColor = false,
                    ) {
                        AgentMeshShell(
                            state = uiState,
                            browserController = browserController,
                        )
                    }
                }
            }
        }

        val localesToRun = StoreCaptureFixtures.locales.filter {
            filterLocale == null || it.folder == filterLocale
        }

        for (copy in localesToRun) {
            val targetLocale = Locale.forLanguageTag(copy.localeTag)
            Locale.setDefault(targetLocale)
            val appLocaleConfig = Configuration(appContext.resources.configuration).apply {
                setLocale(targetLocale)
                setLocales(LocaleList(targetLocale))
            }
            val localizedAppRes = appContext.createConfigurationContext(appLocaleConfig).resources
            AppText.install(
                object : AppText.Source {
                    override fun string(id: Int, args: Array<out Any>): String =
                        if (args.isEmpty()) localizedAppRes.getString(id) else localizedAppRes.getString(id, *args)

                    override fun plural(id: Int, count: Int, args: Array<out Any>): String =
                        localizedAppRes.getQuantityString(id, count, *args)
                },
            )
            val localeDir = File(rootOutDir, copy.folder).apply { mkdirs() }
            val models = buildModels()
            val providers = buildProviders()
            val mcpServers = buildMcpServers(copy)

            // 01 — HERO: Active chat with MCP web-fetch calls & rich Markdown response
            val f1Messages = listOf(
                ChatMessageUi(
                    id = "m1_user",
                    role = MessageRole.USER,
                    text = copy.f1User,
                ),
                ChatMessageUi(
                    id = "m1_ai",
                    role = MessageRole.ASSISTANT,
                    text = copy.f1AssistantMd,
                    toolCalls = listOf(
                        ToolCallUi(
                            uri = "mcp://android.builtin/web-fetch",
                            status = ToolCallStatus.SUCCESS,
                            latencyLabel = "244ms",
                            argsJson = """{"url":"https://finance.yahoo.com/quote/NVDA"}""",
                            resultJson = """{"price":137.77,"change_pct":11.75}""",
                        ),
                        ToolCallUi(
                            uri = "mcp://android.builtin/web-fetch",
                            status = ToolCallStatus.SUCCESS,
                            latencyLabel = "1325ms",
                            argsJson = """{"url":"https://www.nasdaq.com/market-activity/stocks/nvda"}""",
                            resultJson = """{"premarket":134.83,"market_cap":"3.31T"}""",
                        ),
                    ),
                    telemetry = "9.9s · claude-sonnet-4-5",
                ),
            )
            val baseState = AppUiState(
                destination = AppDestination.ACTIVE_CHAT,
                themeMode = ThemeMode.DARK,
                dynamicColor = false,
                activeModelId = "claude-sonnet-4-5",
                activeThreadId = "t1",
                extendedThinkingEnabled = true,
                mcpToolsEnabled = true,
                models = models,
                byokProviders = providers,
                mcpServers = mcpServers,
                threads = listOf(
                    ChatThreadUi(
                        id = "t1",
                        title = "NVDA",
                        timeLabel = "9:41",
                        group = ThreadGroup.TODAY,
                        messages = f1Messages,
                    ),
                ),
                activeMessages = f1Messages,
                autoBackupEnabled = true,
                autoBackupFolderLabel = "Documents/AgentMesh",
                autoBackupMaxSnapshots = 5,
                lastAutoBackupLabel = "07:00",
            )

            renderAndSave(
                frameKey = "${copy.folder}_01",
                localeTag = copy.localeTag,
                state = baseState,
                activeFrameKey = activeFrameKey,
                activeLocaleTag = activeLocaleTag,
                activeState = activeState,
                outFile = File(localeDir, "01.png"),
                settleMs = 250L,
            )

            // 02 — MODELS: Model Selector Bottom Sheet
            renderAndSave(
                frameKey = "${copy.folder}_02",
                localeTag = copy.localeTag,
                state = baseState.copy(
                    showModelSelectorSheet = true,
                    activeMessages = emptyList(),
                ),
                activeFrameKey = activeFrameKey,
                activeLocaleTag = activeLocaleTag,
                activeState = activeState,
                outFile = File(localeDir, "02.png"),
                settleMs = 550L,
            )

            // 03 — OFFLINE: Active chat running locally on-device with Offline Banner
            val f3Messages = listOf(
                ChatMessageUi(
                    id = "m3_user",
                    role = MessageRole.USER,
                    text = copy.f3User,
                ),
                ChatMessageUi(
                    id = "m3_ai",
                    role = MessageRole.ASSISTANT,
                    text = copy.f3AssistantMd,
                    telemetry = copy.f3Telemetry,
                ),
            )
            renderAndSave(
                frameKey = "${copy.folder}_03",
                localeTag = copy.localeTag,
                state = baseState.copy(
                    activeModelId = "qwen-2.5-1.5b-litert",
                    proseFontScale = 0.9f,
                    offlineMode = true,
                    simulateOfflineMode = true,
                    isDeviceOnline = false,
                    activeMessages = f3Messages,
                ),
                activeFrameKey = activeFrameKey,
                activeLocaleTag = activeLocaleTag,
                activeState = activeState,
                outFile = File(localeDir, "03.png"),
                settleMs = 250L,
            )

            // 04 — MCP: MCP Servers Bottom Sheet opened inside Settings
            renderAndSave(
                frameKey = "${copy.folder}_04",
                localeTag = copy.localeTag,
                state = baseState.copy(
                    destination = AppDestination.SETTINGS,
                    pendingSettingsSheet = "MCP",
                ),
                activeFrameKey = activeFrameKey,
                activeLocaleTag = activeLocaleTag,
                activeState = activeState,
                outFile = File(localeDir, "04.png"),
                settleMs = 600L,
            )

            // 05 — APPROVAL: Inline write-action approval card in Active Chat
            val f5Messages = listOf(
                ChatMessageUi(
                    id = "m5_user",
                    role = MessageRole.USER,
                    text = copy.f5User,
                ),
                ChatMessageUi(
                    id = "m5_ai",
                    role = MessageRole.ASSISTANT,
                    text = copy.f5AssistantMd,
                    toolCalls = listOf(
                        ToolCallUi(
                            uri = "mcp://android.builtin/calendar.list_events",
                            status = ToolCallStatus.SUCCESS,
                            latencyLabel = "88ms",
                            argsJson = """{"date":"2026-12-19"}""",
                            resultJson = """[{"title":"Design review","start":"10:30"}]""",
                        ),
                    ),
                ),
            )
            val approvalArgs = """
                {
                  "title": "${copy.f5FocusTitle}",
                  "start": "2026-12-19T08:45",
                  "end": "2026-12-19T10:15",
                  "calendar": "${copy.f5WorkCalendar}"
                }
            """.trimIndent()
            renderAndSave(
                frameKey = "${copy.folder}_05",
                localeTag = copy.localeTag,
                state = baseState.copy(
                    activeModelId = "gemini-2.5-flash",
                    isStreaming = true,
                    activeMessages = f5Messages,
                    pendingApproval = PendingToolApproval(
                        callId = "call_cal_create",
                        conversationId = "t1",
                        serverId = LocalMcpToolProvider.SERVER_CALENDAR,
                        serverName = "Calendar",
                        serverUri = "mcp://android.builtin",
                        toolName = "calendar.create_event",
                        argumentsJson = approvalArgs,
                        isReadOnly = false,
                        isDestructive = false,
                    ),
                ),
                activeFrameKey = activeFrameKey,
                activeLocaleTag = activeLocaleTag,
                activeState = activeState,
                outFile = File(localeDir, "05.png"),
                settleMs = 350L,
            )

            // 06 — BROWSER: Live WebView sheet + status banner + per-domain approval card
            val wikiHtml = buildWikiHtml(copy)
            composeRule.runOnUiThread {
                val wv = browserController.obtainWebViewForSheet(composeRule.activity, isDarkTheme = true)
                wv.loadDataWithBaseURL(
                    "https://${copy.wikiUrl}",
                    wikiHtml,
                    "text/html",
                    "UTF-8",
                    null,
                )
                browserController.detachWebViewFromSheet(wv)
            }
            val wikiDomain = copy.wikiUrl.substringBefore("/")
            renderAndSave(
                frameKey = "${copy.folder}_06",
                localeTag = copy.localeTag,
                state = baseState.copy(
                    browserSessionState = BrowserSessionState(
                        isActive = true,
                        isSheetVisible = true,
                        currentUrl = "https://${copy.wikiUrl}",
                        currentDomain = wikiDomain,
                        pageTitle = copy.wikiTitle,
                        isLoading = false,
                        loadProgress = 100,
                        canGoBack = true,
                        controlMode = BrowserControlMode.AGENT,
                        statusDetail = copy.browserStatus,
                        stepCountThisTurn = 2,
                        maxStepsThisTurn = 10,
                        pendingDomainApproval = PendingDomainApproval(
                            requestId = "req_natgeo",
                            origin = "https://www.nationalgeographic.com",
                            domain = "www.nationalgeographic.com",
                            url = "https://www.nationalgeographic.com/environment/article/glaciers",
                        ),
                    ),
                ),
                activeFrameKey = activeFrameKey,
                activeLocaleTag = activeLocaleTag,
                activeState = activeState,
                outFile = File(localeDir, "06.png"),
                settleMs = 750L,
            )

            // 07 — SCHEDULED: Planned Tasks screen with 4 localized tasks
            renderAndSave(
                frameKey = "${copy.folder}_07",
                localeTag = copy.localeTag,
                state = baseState.copy(
                    destination = AppDestination.PLANNED_TASKS,
                    tasks = buildTasks(copy),
                ),
                activeFrameKey = activeFrameKey,
                activeLocaleTag = activeLocaleTag,
                activeState = activeState,
                outFile = File(localeDir, "07.png"),
                settleMs = 250L,
            )

            // 08 — PRIVACY: Settings screen scrolled to Privacy & Data section
            activeLocaleTag.value = copy.localeTag
            activeState.value = baseState.copy(
                destination = AppDestination.SETTINGS,
                pendingSettingsSheet = null,
            )
            activeFrameKey.value = "${copy.folder}_08"
            composeRule.waitForIdle()
            SystemClock.sleep(200L)
            repeat(3) {
                composeRule.onAllNodes(hasScrollAction())[0].performTouchInput {
                    swipeUp(startY = bottom * 0.85f, endY = top + 120f, durationMillis = 180L)
                }
                composeRule.waitForIdle()
            }
            SystemClock.sleep(300L)
            saveScreenshot(File(localeDir, "08.png"))
        }
    }

    private fun renderAndSave(
        frameKey: String,
        localeTag: String,
        state: AppUiState,
        activeFrameKey: androidx.compose.runtime.MutableState<String>,
        activeLocaleTag: androidx.compose.runtime.MutableState<String>,
        activeState: androidx.compose.runtime.MutableState<AppUiState>,
        outFile: File,
        settleMs: Long,
    ) {
        activeLocaleTag.value = localeTag
        activeState.value = state
        activeFrameKey.value = frameKey
        composeRule.waitForIdle()
        SystemClock.sleep(settleMs)
        composeRule.waitForIdle()
        saveScreenshot(outFile)
    }

    private fun saveScreenshot(outFile: File) {
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: error("uiAutomation.takeScreenshot() returned null for ${outFile.absolutePath}")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bitmap.recycle()
    }

    private fun buildModels(): List<ModelOptionUi> = listOf(
        ModelOptionUi(
            id = "claude-sonnet-4-5",
            name = "claude-sonnet-4-5",
            shortName = "claude-sonnet-4-5",
            runtime = ModelRuntime.BYOK,
            provider = "Anthropic",
            speedOrLatency = "200k ctx",
            installed = true,
            isConfigured = true,
        ),
        ModelOptionUi(
            id = "gemini-2.5-flash",
            name = "gemini-2.5-flash",
            shortName = "gemini-2.5-flash",
            runtime = ModelRuntime.BYOK,
            provider = "Google Gemini",
            speedOrLatency = "1M ctx",
            installed = true,
            isConfigured = true,
            supportsImageGeneration = true,
            canToggleImageOutput = true,
        ),
        ModelOptionUi(
            id = "gpt-5",
            name = "gpt-5",
            shortName = "gpt-5",
            runtime = ModelRuntime.BYOK,
            provider = "OpenAI",
            speedOrLatency = "400k ctx",
            installed = true,
            isConfigured = true,
            supportsImageGeneration = true,
            canToggleImageOutput = true,
        ),
        ModelOptionUi(
            id = "llama-3.3-70b",
            name = "llama-3.3-70b",
            shortName = "llama-3.3-70b",
            runtime = ModelRuntime.BYOK,
            provider = "LiteLLM · 192.168.1.10",
            speedOrLatency = "LAN",
            installed = true,
            isConfigured = true,
            isReachableOffline = true,
        ),
        ModelOptionUi(
            id = "qwen-2.5-1.5b-litert",
            name = "Qwen 2.5 1.5B",
            shortName = "Qwen 2.5 1.5B",
            runtime = ModelRuntime.LOCAL,
            provider = "LiteRT-LM",
            quantization = "Q8",
            ramLabel = "2.0 GB RAM",
            speedOrLatency = "18.4 tok/s",
            sizeLabel = "1.1 GB",
            installed = true,
            isConfigured = true,
            isReachableOffline = true,
        ),
    )

    private fun buildProviders(): List<ByokProviderUi> = listOf(
        ByokProviderUi(
            id = "anthropic",
            name = "Anthropic",
            providerType = "ANTHROPIC",
            baseUrl = "https://api.anthropic.com/v1",
            isConnected = true,
            hasStoredKey = true,
            modelCount = 6,
        ),
        ByokProviderUi(
            id = "gemini",
            name = "Google Gemini",
            providerType = "OPENAI_COMPATIBLE",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
            isConnected = true,
            hasStoredKey = true,
            modelCount = 8,
        ),
        ByokProviderUi(
            id = "openai",
            name = "OpenAI",
            providerType = "OPENAI_COMPATIBLE",
            baseUrl = "https://api.openai.com/v1",
            isConnected = true,
            hasStoredKey = true,
            modelCount = 12,
        ),
    )

    private fun buildMcpServers(copy: LocalizedCaptureCopy): List<McpServerUi> = listOf(
        McpServerUi(
            id = "builtin_android",
            name = "Android Built-in",
            url = "mcp://android.builtin",
            toolCount = 5,
            enabled = true,
            isBuiltIn = true,
            permissionMode = McpPermissionMode.AUTO_READ_ONLY,
        ),
        McpServerUi(
            id = LocalMcpToolProvider.SERVER_DEVICE_BROWSER,
            name = "Local Browser",
            url = "mcp://device.browser",
            toolCount = 5,
            enabled = true,
            isBuiltIn = true,
            permissionMode = McpPermissionMode.AUTO_READ_ONLY,
        ),
        McpServerUi(
            id = "github_mcp",
            name = "GitHub",
            url = "https://api.githubcopilot.com/mcp",
            toolCount = 14,
            enabled = true,
            isBuiltIn = false,
            hasStoredToken = true,
            permissionMode = McpPermissionMode.AUTO_READ_ONLY,
        ),
        McpServerUi(
            id = "ha_mcp",
            name = "Home Assistant",
            url = "http://192.168.1.42:8123/mcp",
            toolCount = 9,
            enabled = true,
            isBuiltIn = false,
            hasStoredToken = true,
            permissionMode = McpPermissionMode.AUTO_READ_ONLY,
        ),
        McpServerUi(
            id = "notes_mcp",
            name = copy.notesServerName,
            url = "https://notes.example.com/sse",
            toolCount = 6,
            enabled = true,
            isBuiltIn = false,
            hasStoredToken = true,
            permissionMode = McpPermissionMode.AUTO_READ_ONLY,
        ),
    )

    private fun buildTasks(copy: LocalizedCaptureCopy): List<ScheduledTaskUi> = listOf(
        ScheduledTaskUi(
            id = "task_1",
            title = copy.t1Title,
            prompt = copy.t1Summary,
            scheduleLabel = copy.t1Schedule,
            modelLabel = "gemini-2.5-flash",
            mcpServerIds = listOf("calendar", "web-fetch"),
            requireWifi = true,
            requireCharging = false,
            isEnabled = true,
            lastRunLabel = "07:02 · 14.2s",
            lastStatus = "SUCCESS",
            runLog = TaskRunLogUi(
                durationLabel = "14.2s",
                tokenCountLabel = "640 tok",
                calls = listOf(
                    TaskToolTraceUi("mcp://android.builtin/calendar.list_events", "82ms", "Success"),
                    TaskToolTraceUi("mcp://android.builtin/web-fetch", "310ms", "Success"),
                ),
                summary = copy.t1Summary,
            ),
        ),
        ScheduledTaskUi(
            id = "task_2",
            title = copy.t2Title,
            prompt = copy.t2Title,
            scheduleLabel = copy.t2Schedule,
            modelLabel = "claude-sonnet-4-5",
            mcpServerIds = listOf("notes"),
            requireWifi = true,
            requireCharging = false,
            isEnabled = true,
            lastRunLabel = copy.t2LastRun,
            lastStatus = "SUCCESS",
            runLog = TaskRunLogUi(
                durationLabel = "9.4s",
                tokenCountLabel = "480 tok",
                calls = listOf(
                    TaskToolTraceUi("mcp://notes/list_unread", "195ms", "Success"),
                ),
                summary = copy.t2Title,
            ),
        ),
        ScheduledTaskUi(
            id = "task_3",
            title = copy.t3Title,
            prompt = copy.t3Title,
            scheduleLabel = copy.t3Schedule,
            modelLabel = "gpt-5",
            mcpServerIds = listOf("web-fetch"),
            requireWifi = true,
            requireCharging = false,
            isEnabled = true,
            lastRunLabel = copy.t2LastRun,
            lastStatus = "SUCCESS",
            runLog = TaskRunLogUi(
                durationLabel = "11.8s",
                tokenCountLabel = "720 tok",
                calls = emptyList(),
                summary = copy.t3Title,
            ),
        ),
        ScheduledTaskUi(
            id = "task_4",
            title = copy.t4Title,
            prompt = copy.t4Title,
            scheduleLabel = copy.t4Schedule,
            modelLabel = "Qwen 2.5 1.5B",
            mcpServerIds = listOf("files"),
            requireWifi = false,
            requireCharging = true,
            isEnabled = false,
            lastRunLabel = copy.t2LastRun,
            lastStatus = "SUCCESS",
            runLog = TaskRunLogUi(
                durationLabel = "18.6s",
                tokenCountLabel = "510 tok",
                calls = emptyList(),
                summary = copy.t4Title,
            ),
        ),
    )

    private fun buildWikiHtml(copy: LocalizedCaptureCopy): String = """
        <!doctype html>
        <html>
        <head>
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <style>
          body {
            margin: 0;
            padding: 18px 20px;
            background: #14191F;
            color: #E6EDF3;
            font-family: -apple-system, Roboto, "Noto Sans", sans-serif;
            line-height: 1.62;
          }
          h1 {
            margin: 0 0 4px 0;
            font-family: Georgia, serif;
            font-size: 26px;
            font-weight: 500;
            border-bottom: 1px solid #2D3744;
            padding-bottom: 6px;
            color: #F0F6FC;
          }
          .tag {
            font-size: 12px;
            color: #8B98A6;
            margin: 6px 0 14px 0;
          }
          p {
            font-size: 15px;
            margin: 0 0 16px 0;
            color: #D2DCE6;
          }
          .hero {
            height: 156px;
            border-radius: 10px;
            background: linear-gradient(155deg, #2D6FA8 0%, #7CC4FA 52%, #D4ECFF 100%);
            border: 1px solid #2D3744;
            position: relative;
            overflow: hidden;
          }
          .ridge1 {
            position: absolute;
            bottom: 0; left: -10%; right: 20%; height: 74px;
            background: linear-gradient(180deg, #E8F4FD, #9CCAEB);
            clip-path: polygon(0 100%, 32% 18%, 68% 68%, 100% 100%);
          }
          .ridge2 {
            position: absolute;
            bottom: 0; left: 28%; right: -10%; height: 92px;
            background: linear-gradient(180deg, #FFFFFF, #7BB6E0);
            clip-path: polygon(0 100%, 48% 12%, 100% 100%);
          }
        </style>
        </head>
        <body>
          <h1>${copy.wikiTitle}</h1>
          <div class="tag">${copy.wikiTag}</div>
          <p>${copy.wikiBodyHtml}</p>
          <div class="hero"><div class="ridge1"></div><div class="ridge2"></div></div>
        </body>
        </html>
    """.trimIndent()
}
