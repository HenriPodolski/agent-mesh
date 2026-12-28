package com.webjected.agentmesh.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PersistableBundle
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.webjected.agentmesh.BuildConfig
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.browser.DeviceBrowserController
import com.webjected.agentmesh.data.browser.DomainApprovalDecision
import com.webjected.agentmesh.data.images.ImageAspectRatio
import com.webjected.agentmesh.data.images.PersistedGeneratedImage
import com.webjected.agentmesh.data.mcp.LocalMcpToolProvider
import com.webjected.agentmesh.data.network.LocalNetworkAccess
import com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
import com.webjected.agentmesh.data.mcp.ToolApprovalDecision
import com.webjected.agentmesh.data.safety.AiOutputReportBuilder
import com.webjected.agentmesh.data.text.AppText
import com.webjected.agentmesh.data.worker.TaskScheduleSpec
import com.webjected.agentmesh.data.workspace.FolderAccessMode
import com.webjected.agentmesh.data.workspace.WorkspacePathPolicy
import com.webjected.agentmesh.ui.about.AboutScreen
import com.webjected.agentmesh.ui.browser.AgentBrowsingPill
import com.webjected.agentmesh.ui.browser.BrowserDomainApprovalCard
import com.webjected.agentmesh.ui.browser.DeviceBrowserSheet
import com.webjected.agentmesh.ui.chat.ActiveChatScreen
import com.webjected.agentmesh.ui.chat.EmptyChatScreen
import com.webjected.agentmesh.ui.components.AgentMeshTopBar
import com.webjected.agentmesh.ui.components.AttachmentSheet
import com.webjected.agentmesh.ui.components.BackupImagesChoiceDialog
import com.webjected.agentmesh.ui.components.ChatComposer
import com.webjected.agentmesh.ui.components.ImageOptionsBottomSheet
import com.webjected.agentmesh.ui.components.ModelSelectorSheet
import com.webjected.agentmesh.ui.components.OfflineBanner
import com.webjected.agentmesh.ui.components.ReportAiOutputSheet
import com.webjected.agentmesh.ui.drawer.HistoryDrawerSheet
import com.webjected.agentmesh.ui.model.AppBackNavigationPolicy
import com.webjected.agentmesh.ui.model.AppDestination
import com.webjected.agentmesh.ui.model.AppUiState
import com.webjected.agentmesh.ui.model.BackNavigationAction
import com.webjected.agentmesh.ui.model.ByokPreset
import com.webjected.agentmesh.ui.model.ErrorAction
import com.webjected.agentmesh.ui.model.McpPermissionMode
import com.webjected.agentmesh.ui.settings.SettingsScreen
import com.webjected.agentmesh.ui.tasks.PlannedTasksScreen
import com.webjected.agentmesh.ui.theme.AgentMeshRadius
import com.webjected.agentmesh.ui.theme.AgentMeshTheme
import com.webjected.agentmesh.ui.theme.ResponsiveMaxWidthBox
import com.webjected.agentmesh.data.model.ThemeMode
import com.webjected.agentmesh.ui.theme.isExpandedWindowWidth
import com.webjected.agentmesh.ui.workspace.FolderInspectorSheet
import com.webjected.agentmesh.ui.workspace.FolderModelUnsupportedBanner
import com.webjected.agentmesh.ui.workspace.FolderTrustDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun AgentMeshApp(
    deepLinkConversationId: String? = null,
    onConsumeDeepLink: () -> Unit = {},
    viewModel: AppViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val composerText by viewModel.composerText.collectAsStateWithLifecycle(
        initialValue = "",
        context = Dispatchers.Main.immediate,
    )
    val localeTags = LocalConfiguration.current.locales.toLanguageTags()
    LaunchedEffect(localeTags) { viewModel.onLocaleChanged(localeTags) }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    // Prevent Recents screenshots and screen recording while Incognito mode is active.
    DisposableEffect(context, state.isIncognito) {
        val window = context.findActivity()?.window
        if (state.isIncognito) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (state.isIncognito) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    var showAttachmentSheet by remember { mutableStateOf(false) }
    var pendingCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var isFolderReconnectPick by rememberSaveable { mutableStateOf(false) }

    val chatFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        val reconnect = isFolderReconnectPick
        isFolderReconnectPick = false
        if (uri != null) {
            viewModel.onFolderPicked(uri, isReconnect = reconnect)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) viewModel.addImageAttachment(uri)
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { captured ->
        val uri = pendingCameraUriString?.toUri()
        pendingCameraUriString = null
        if (captured && uri != null) {
            viewModel.addImageAttachment(uri)
        } else if (uri != null) {
            viewModel.cleanupTempCameraUri(uri)
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.addDocumentAttachment(uri)
    }

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.setMcpServerEnabled(LocalMcpToolProvider.SERVER_CALENDAR, true)
            viewModel.emitSnackbar(AppText.get(R.string.snack_calendar_enabled))
        } else {
            viewModel.emitSnackbar(AppText.get(R.string.snack_calendar_denied))
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            viewModel.emitSnackbar(AppText.get(R.string.snack_notifications_disabled))
        }
    }

    val localModelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importLocalModel(uri)
    }

    val backupFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            val label = uri.lastPathSegment
                ?.substringAfterLast(':')
                ?.ifBlank { AppText.get(R.string.folder_selected_fallback) }
                ?: AppText.get(R.string.folder_selected_fallback)
            viewModel.setAutoBackupFolder(uri.toString(), label)
        }
    }

    val localNetworkPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { viewModel.onLocalNetworkPromptAnswered() }

    @SuppressLint("InlinedApi") // Only asked on Android 17+, see LocalNetworkAccess.isGranted.
    fun withLocalNetwork(contactsLocalNetwork: Boolean, action: () -> Unit) = viewModel.runWithLocalNetwork(
        contactsLocalNetwork = contactsLocalNetwork,
        askPermission = { localNetworkPermissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) },
        action = action,
    )

    fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(deepLinkConversationId) {
        val convId = deepLinkConversationId ?: return@LaunchedEffect
        viewModel.selectThread(convId)
        onConsumeDeepLink()
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is AppUiEvent.Snackbar -> snackbarHostState.showSnackbar(event.message)
                is AppUiEvent.ShareText -> {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, event.subject)
                        putExtra(Intent.EXTRA_TEXT, event.text)
                    }
                    context.startActivity(Intent.createChooser(intent, AppText.get(R.string.share_response_title)))
                }
                is AppUiEvent.ShareFile -> {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = event.mimeType
                        putExtra(Intent.EXTRA_STREAM, event.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, event.title))
                }
                is AppUiEvent.OpenUrl -> {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, event.url.toUri()))
                    }.onFailure {
                        snackbarHostState.showSnackbar(AppText.get(R.string.snack_signin_browser_failed))
                    }
                }
            }
        }
    }

    AgentMeshShell(
        state = state,
        composerText = composerText,
        snackbarHostState = snackbarHostState,
        onNavigate = viewModel::navigateTo,
        onStartNewChat = viewModel::startNewChat,
        onSelectThread = viewModel::selectThread,
        onTogglePinThread = viewModel::togglePinThread,
        onRenameThread = viewModel::renameThread,
        onDeleteThread = viewModel::deleteThread,
        onSearchQueryChange = viewModel::updateDrawerSearch,
        onComposerTextChange = viewModel::updateComposerText,
        onSendOrStop = { withLocalNetwork(viewModel.chatUsesLocalNetwork(), viewModel::handleSendOrStop) },
        onStarterPromptClick = { withLocalNetwork(viewModel.chatUsesLocalNetwork()) { viewModel.sendMessage(it) } },
        onAttachClick = { showAttachmentSheet = true },
        showAttachmentSheet = showAttachmentSheet,
        onDismissAttachmentSheet = { showAttachmentSheet = false },
        onPickPhotos = {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        },
        onTakePhoto = {
            val uri = viewModel.createTempCameraUri()
            pendingCameraUriString = uri.toString()
            cameraLauncher.launch(uri)
        },
        onPickDocument = {
            documentPickerLauncher.launch(
                arrayOf(
                    "application/pdf",
                    "text/*",
                    "application/json",
                    "application/xml",
                ),
            )
        },
        onPickFolder = {
            isFolderReconnectPick = false
            chatFolderPickerLauncher.launch(null)
        },
        onReconnectFolder = {
            isFolderReconnectPick = true
            chatFolderPickerLauncher.launch(null)
        },
        onConfirmFolderTrust = viewModel::confirmFolderTrust,
        onCancelFolderTrust = viewModel::cancelFolderTrust,
        onOpenFolderInspector = viewModel::openFolderInspector,
        onCloseFolderInspector = viewModel::closeFolderInspector,
        onSetFolderAccessMode = viewModel::setAttachedFolderAccessMode,
        onSetFolderLoadAgentsMd = viewModel::setAttachedFolderLoadAgentsMd,
        onDetachFolder = viewModel::detachAttachedFolder,
        onRemoveAttachment = viewModel::removeAttachment,
        onOpenMcpSettings = viewModel::openMcpSettings,
        onSelectModel = viewModel::selectModel,
        onSetModelSelectorVisible = viewModel::setModelSelectorVisible,
        onToggleExtendedThinking = viewModel::toggleExtendedThinking,
        onToggleMcpTools = viewModel::toggleMcpTools,
        onToggleIncognito = viewModel::toggleIncognito,
        onToolApprovalDecision = viewModel::resolveToolApproval,
        onToggleToolAccordion = viewModel::toggleToolAccordion,
        onToggleThinkingAccordion = viewModel::toggleThinkingAccordion,
        onCopyText = { text ->
            copyToClipboard(context, text, isSensitive = state.isIncognito)
            viewModel.emitSnackbar(AppText.get(R.string.snack_copied))
        },
        onSubmitAiOutputReport = { reasonLabel, note, includedOutput, modelLabel ->
            val mailtoUri = AiOutputReportBuilder.buildMailtoUri(
                reasonLabel = reasonLabel,
                modelLabel = modelLabel,
                userNote = note,
                includedOutput = includedOutput,
                appVersion = BuildConfig.VERSION_NAME,
            )
            val launched = runCatching {
                context.startActivity(Intent(Intent.ACTION_SENDTO, mailtoUri.toUri()))
            }.isSuccess
            if (!launched) {
                val body = AiOutputReportBuilder.buildReportBody(
                    reasonLabel = reasonLabel,
                    modelLabel = modelLabel,
                    userNote = note,
                    includedOutput = includedOutput,
                    appVersion = BuildConfig.VERSION_NAME,
                )
                copyToClipboard(context, body, isSensitive = state.isIncognito)
                viewModel.emitSnackbar(
                    AppText.get(R.string.snack_report_copied_fallback, AiOutputReportBuilder.REPORT_EMAIL),
                )
            }
        },
        onRegenerateLast = { withLocalNetwork(viewModel.chatUsesLocalNetwork(), viewModel::regenerateLastResponse) },
        onShareText = viewModel::shareText,
        onExportThreadMarkdown = viewModel::exportCurrentThreadMarkdown,
        onEditUserMessage = { messageId, newPrompt ->
            withLocalNetwork(viewModel.chatUsesLocalNetwork()) { viewModel.editUserMessage(messageId, newPrompt) }
        },
        onErrorAction = viewModel::handleErrorAction,
        onToggleImageGeneration = viewModel::setImageGenerationEnabled,
        onSelectImageAspectRatio = viewModel::setImageAspectRatio,
        onSaveGeneratedImage = viewModel::saveGeneratedImage,
        onShareGeneratedImage = viewModel::shareGeneratedImage,
        onToggleTask = { id ->
            requestNotificationPermissionIfNeeded()
            viewModel.toggleTask(id)
        },
        onRunTaskNow = { id ->
            requestNotificationPermissionIfNeeded()
            viewModel.runTaskNow(id)
        },
        onSaveTask = { taskId, title, prompt, scheduleSpec, model, mcps, charging, wifi, deliveryMode, targetThreadId ->
            requestNotificationPermissionIfNeeded()
            viewModel.saveTask(
                taskId = taskId,
                title = title,
                prompt = prompt,
                scheduleSpec = scheduleSpec,
                modelLabel = model,
                mcpServerIds = mcps,
                requireCharging = charging,
                requireWifi = wifi,
                deliveryMode = deliveryMode,
                targetConversationId = targetThreadId,
            )
        },
        onDeleteTask = viewModel::deleteTask,
        onThemeModeChange = viewModel::setThemeMode,
        onToggleDynamicColor = viewModel::toggleDynamicColor,
        onProseFontScaleChange = viewModel::setProseFontScale,
        onContextTokenCapChange = viewModel::setContextTokenCap,
        onToggleOfflineMode = viewModel::toggleSimulateOfflineMode,
        onConnectAndSaveProvider = { id, preset, name, url, key, type, model, selfSigned, http11 ->
            withLocalNetwork(LocalNetworkAccess.isLocalNetworkUrl(EndpointAutoDetector.normalizeInputUrl(url))) {
                viewModel.connectAndSaveProvider(id, preset, name, url, key, type, model, selfSigned, http11)
            }
        },
        onDeleteProvider = viewModel::deleteByokProvider,
        onClearProviderFormFeedback = viewModel::clearProviderFormFeedback,
        onStartOpenRouterSignIn = viewModel::startOpenRouterSignIn,
        onOpenExternalUrl = viewModel::openExternalUrl,
        onConsumePendingSettingsSheet = viewModel::consumePendingSettingsSheet,
        onToggleMcpServer = { serverId ->
            val target = state.mcpServers.firstOrNull { it.id == serverId }
            if (serverId == LocalMcpToolProvider.SERVER_CALENDAR && target != null && !target.enabled) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_CALENDAR,
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    viewModel.toggleMcpServer(serverId)
                } else {
                    calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                }
            } else {
                viewModel.toggleMcpServer(serverId)
            }
        },
        onSaveRemoteMcpServer = { id, name, url, token, mode ->
            withLocalNetwork(LocalNetworkAccess.isLocalNetworkUrl(EndpointAutoDetector.normalizeInputUrl(url))) {
                viewModel.saveRemoteMcpServer(id, name, url, token, mode)
            }
        },
        onUpdateMcpPermissionMode = viewModel::updateMcpPermissionMode,
        onDeleteMcpServer = viewModel::deleteMcpServer,
        onClearMcpFormFeedback = viewModel::clearMcpFormFeedback,
        onBrowserMaxStepsChange = viewModel::setBrowserMaxSteps,
        onBrowserPersistCookiesChange = viewModel::setBrowserPersistSessionCookies,
        browserController = viewModel.browserController,
        onOpenBrowserSheet = viewModel::openBrowserSheet,
        onHideBrowserSheet = viewModel::hideBrowserSheet,
        onTakeOverBrowser = viewModel::takeOverBrowser,
        onResumeBrowserAgent = viewModel::resumeBrowserAgent,
        onStopAndCloseBrowser = viewModel::stopAndCloseBrowser,
        onResolveBrowserDomainApproval = viewModel::resolveBrowserDomainApproval,
        onStartLocalModelDownload = { id ->
            requestNotificationPermissionIfNeeded()
            viewModel.startLocalModelDownload(id)
        },
        onCancelLocalModelDownload = viewModel::cancelLocalModelDownload,
        onImportLocalModelClick = { localModelPickerLauncher.launch(arrayOf("*/*")) },
        onDeleteLocalModel = viewModel::deleteLocalModel,
        onHuggingFaceTokenChange = viewModel::updateHuggingFaceToken,
        onVerifyHuggingFaceAccess = viewModel::verifyHuggingFaceAccess,
        onUpdateSystemPrompt = viewModel::updateSystemPrompt,
        onExportAllData = viewModel::requestExportAllData,
        onToggleAutoBackup = viewModel::setAutoBackupEnabled,
        onChooseAutoBackupFolder = { backupFolderPickerLauncher.launch(null) },
        onAutoBackupMaxSnapshotsChange = viewModel::setAutoBackupMaxSnapshots,
        onToggleAutoBackupIncludeImages = viewModel::setAutoBackupIncludeImages,
        onRunAutoBackupNow = viewModel::runAutoBackupNow,
        onConfirmBackupPrompt = viewModel::confirmBackupPrompt,
        onDismissBackupPrompt = viewModel::dismissBackupPrompt,
        onClearQuarantine = viewModel::clearQuarantine,
        onClearCache = viewModel::clearCache,
        onWipeAllData = viewModel::wipeAllLocalData,
        onRefreshTipProducts = viewModel::refreshTipProducts,
        onSelectTipProduct = { productId ->
            viewModel.purchaseTip(context.findActivity(), productId)
        },
        onDismissTipThankYou = viewModel::dismissTipThankYou,
        onShowMessage = viewModel::emitSnackbar,
    )
}

@Composable
fun AgentMeshShell(
    state: AppUiState,
    composerText: String = state.composerText,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onNavigate: (AppDestination) -> Unit = {},
    onStartNewChat: () -> Unit = {},
    onSelectThread: (String) -> Unit = {},
    onTogglePinThread: (String) -> Unit = {},
    onRenameThread: (String, String) -> Unit = { _, _ -> },
    onDeleteThread: (String) -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onComposerTextChange: (String) -> Unit = {},
    onSendOrStop: () -> Unit = {},
    onStarterPromptClick: (String) -> Unit = {},
    onAttachClick: () -> Unit = {},
    showAttachmentSheet: Boolean = false,
    onDismissAttachmentSheet: () -> Unit = {},
    onPickPhotos: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    onPickDocument: () -> Unit = {},
    onPickFolder: () -> Unit = {},
    onReconnectFolder: () -> Unit = {},
    onConfirmFolderTrust: (Boolean) -> Unit = {},
    onCancelFolderTrust: () -> Unit = {},
    onOpenFolderInspector: () -> Unit = {},
    onCloseFolderInspector: () -> Unit = {},
    onSetFolderAccessMode: (FolderAccessMode) -> Unit = {},
    onSetFolderLoadAgentsMd: (Boolean) -> Unit = {},
    onDetachFolder: () -> Unit = {},
    onRemoveAttachment: (String) -> Unit = {},
    onOpenMcpSettings: () -> Unit = {},
    onSelectModel: (String) -> Unit = {},
    onSetModelSelectorVisible: (Boolean) -> Unit = {},
    onToggleExtendedThinking: () -> Unit = {},
    onToggleMcpTools: () -> Unit = {},
    onToggleIncognito: () -> Unit = {},
    onToolApprovalDecision: (String, ToolApprovalDecision) -> Unit = { _, _ -> },
    onToggleToolAccordion: (String) -> Unit = {},
    onToggleThinkingAccordion: (String) -> Unit = {},
    onCopyText: (String) -> Unit = {},
    onRegenerateLast: () -> Unit = {},
    onShareText: (String) -> Unit = {},
    onExportThreadMarkdown: () -> Unit = {},
    onEditUserMessage: (String, String) -> Unit = { _, _ -> },
    onErrorAction: (ErrorAction) -> Unit = {},
    onToggleTask: (String) -> Unit = {},
    onRunTaskNow: (String) -> Unit = {},
    onSaveTask: (String?, String, String, TaskScheduleSpec, String, List<String>, Boolean, Boolean, String, String?) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onDeleteTask: (String) -> Unit = {},
    onThemeModeChange: (ThemeMode) -> Unit = {},
    onToggleDynamicColor: () -> Unit = {},
    onProseFontScaleChange: (Float) -> Unit = {},
    onContextTokenCapChange: (Int) -> Unit = {},
    onToggleOfflineMode: () -> Unit = {},
    onConnectAndSaveProvider: (String?, ByokPreset, String, String, String?, String?, String?, Boolean, Boolean) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onDeleteProvider: (String) -> Unit = {},
    onClearProviderFormFeedback: () -> Unit = {},
    onStartOpenRouterSignIn: () -> Unit = {},
    onOpenExternalUrl: (String) -> Unit = {},
    onConsumePendingSettingsSheet: () -> Unit = {},
    onToggleMcpServer: (String) -> Unit = {},
    onSaveRemoteMcpServer: (String?, String, String, String?, McpPermissionMode) -> Unit = { _, _, _, _, _ -> },
    onUpdateMcpPermissionMode: (String, McpPermissionMode) -> Unit = { _, _ -> },
    onDeleteMcpServer: (String) -> Unit = {},
    onClearMcpFormFeedback: () -> Unit = {},
    onBrowserMaxStepsChange: (Int) -> Unit = {},
    onBrowserPersistCookiesChange: (Boolean) -> Unit = {},
    browserController: DeviceBrowserController? = null,
    onOpenBrowserSheet: () -> Unit = {},
    onHideBrowserSheet: () -> Unit = {},
    onTakeOverBrowser: () -> Unit = {},
    onResumeBrowserAgent: () -> Unit = {},
    onStopAndCloseBrowser: () -> Unit = {},
    onResolveBrowserDomainApproval: (String, DomainApprovalDecision) -> Unit = { _, _ -> },
    onStartLocalModelDownload: (String) -> Unit = {},
    onCancelLocalModelDownload: (String) -> Unit = {},
    onImportLocalModelClick: () -> Unit = {},
    onDeleteLocalModel: (String) -> Unit = {},
    onHuggingFaceTokenChange: (String) -> Unit = {},
    onVerifyHuggingFaceAccess: (String) -> Unit = {},
    onUpdateSystemPrompt: (String) -> Unit = {},
    onExportAllData: () -> Unit = {},
    onToggleAutoBackup: (Boolean) -> Unit = {},
    onChooseAutoBackupFolder: () -> Unit = {},
    onAutoBackupMaxSnapshotsChange: (Int) -> Unit = {},
    onToggleAutoBackupIncludeImages: (Boolean) -> Unit = {},
    onRunAutoBackupNow: () -> Unit = {},
    onConfirmBackupPrompt: (Boolean) -> Unit = {},
    onDismissBackupPrompt: () -> Unit = {},
    onToggleImageGeneration: (Boolean) -> Unit = {},
    onSelectImageAspectRatio: (ImageAspectRatio) -> Unit = {},
    onSaveGeneratedImage: (PersistedGeneratedImage) -> Unit = {},
    onShareGeneratedImage: (PersistedGeneratedImage) -> Unit = {},
    onClearQuarantine: () -> Unit = {},
    onClearCache: () -> Unit = {},
    onWipeAllData: () -> Unit = {},
    onRefreshTipProducts: () -> Unit = {},
    onSelectTipProduct: (String) -> Unit = {},
    onDismissTipThankYou: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onSubmitAiOutputReport: (reasonLabel: String, note: String, includedOutput: String?, modelLabel: String) -> Unit = { _, _, _, _ -> },
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showImageOptionsSheet by remember { mutableStateOf(false) }
    var showReportSheet by remember { mutableStateOf(false) }
    var reportTargetOutput by remember { mutableStateOf<String?>(null) }
    var reportTargetModel by remember { mutableStateOf("") }

    val isExpanded = isExpandedWindowWidth()
    val backAction = AppBackNavigationPolicy.resolve(
        isDrawerOpen = !isExpanded && drawerState.isOpen,
        destination = state.destination,
        activeThreadId = state.activeThreadId,
    )
    // The open drawer sheet handles Back itself (with the Predictive Back gesture, via its drawerState);
    // only intercept Back when navigating back from secondary destinations (Settings/Tasks/About).
    BackHandler(enabled = backAction is BackNavigationAction.NavigateTo) {
        if (backAction is BackNavigationAction.NavigateTo) {
            onNavigate(backAction.destination)
        }
    }

    AgentMeshTheme(
        themeMode = state.themeMode,
        dynamicColor = state.dynamicColor,
        proseFontScale = state.proseFontScale,
    ) {
        val drawerContent: @Composable () -> Unit = {
            HistoryDrawerSheet(
                threads = state.threads,
                activeThreadId = state.activeThreadId,
                currentDestination = state.destination,
                activeTaskCount = state.activeTaskCount,
                enabledMcpCount = state.enabledMcpCount,
                searchQuery = state.drawerSearchQuery,
                onSearchQueryChange = onSearchQueryChange,
                onNewChat = {
                    if (!isExpanded) scope.launch { drawerState.close() }
                    onStartNewChat()
                },
                onNavigateToTasks = {
                    if (!isExpanded) scope.launch { drawerState.close() }
                    onNavigate(AppDestination.PLANNED_TASKS)
                },
                onNavigateToSettings = {
                    if (!isExpanded) scope.launch { drawerState.close() }
                    onNavigate(AppDestination.SETTINGS)
                },
                onNavigateToAbout = {
                    if (!isExpanded) scope.launch { drawerState.close() }
                    onNavigate(AppDestination.ABOUT)
                },
                onSelectThread = { id ->
                    if (!isExpanded) scope.launch { drawerState.close() }
                    onSelectThread(id)
                },
                onTogglePinThread = onTogglePinThread,
                onRenameThread = onRenameThread,
                onDeleteThread = onDeleteThread,
                onCloseDrawer = { scope.launch { drawerState.close() } },
                isPermanent = isExpanded,
                isLoading = state.isLoading,
                drawerState = drawerState,
            )
        }

        val mainScaffold: @Composable () -> Unit = {
            val isChatScreen = state.destination == AppDestination.EMPTY_CHAT ||
                state.destination == AppDestination.ACTIVE_CHAT

            Scaffold(
                containerColor = MaterialTheme.colorScheme.surface,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    Column {
                        AgentMeshTopBar(
                            title = when (state.destination) {
                                AppDestination.PLANNED_TASKS -> stringResource(R.string.nav_planned_tasks)
                                AppDestination.SETTINGS -> stringResource(R.string.nav_settings)
                                AppDestination.ABOUT -> stringResource(R.string.nav_about)
                                else -> null
                            },
                            activeModel = if (isChatScreen && !state.isLoading) state.activeModel else null,
                            isIncognito = state.isIncognito,
                            showDrawerButton = !isExpanded,
                            onOpenDrawer = { scope.launch { drawerState.open() } },
                            onModelPillClick = if (isChatScreen) {
                                { onSetModelSelectorVisible(true) }
                            } else {
                                null
                            },
                            onToggleIncognito = if (isChatScreen) onToggleIncognito else null,
                            onNewChatClick = if (isChatScreen) onStartNewChat else null,
                        )
                        OfflineBanner(
                            visible = state.offlineMode,
                            isModelReachableOffline = state.activeModel.isReachableOffline,
                            onSwitchModelClick = { onSetModelSelectorVisible(true) },
                        )
                    }
                },
                bottomBar = {
                    if (isChatScreen && state.hasAvailableModel) {
                        ResponsiveMaxWidthBox {
                            Column {
                                val browserState = state.browserSessionState
                                if (browserState.pendingDomainApproval != null && !browserState.isSheetVisible) {
                                    BrowserDomainApprovalCard(
                                        approval = browserState.pendingDomainApproval,
                                        onDecision = onResolveBrowserDomainApproval,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                                    )
                                }
                                if (browserState.isActive) {
                                    AgentBrowsingPill(
                                        state = browserState,
                                        onClick = onOpenBrowserSheet,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                }
                                if (state.showFolderModelSwitchBanner) {
                                    FolderModelUnsupportedBanner(
                                        modelShortName = state.activeModel.shortName,
                                        onSwitchModelClick = { onSetModelSelectorVisible(true) },
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                                    )
                                }
                                ChatComposer(
                                    text = composerText,
                                    isStreaming = state.isStreaming,
                                    activeMcpCount = state.enabledMcpCount,
                                    mcpEnabled = state.mcpToolsEnabled,
                                    attachments = state.pendingAttachments,
                                    attachedFolder = state.attachedFolder,
                                    attachedFolderInspection = state.attachedFolderInspection,
                                    contextBudget = state.contextBudget,
                                    supportsImageGeneration = state.activeModel.supportsImageGeneration,
                                    canToggleImageOutput = state.activeModel.canToggleImageOutput,
                                    imageGenerationOptions = state.imageGenerationOptions,
                                    onImageOptionsClick = { showImageOptionsSheet = true },
                                    onTextChange = onComposerTextChange,
                                    onSendOrStop = onSendOrStop,
                                    onAttachClick = onAttachClick,
                                    onRemoveAttachment = onRemoveAttachment,
                                    onFolderPillClick = {
                                        if (state.attachedFolderInspection?.hasAccess == false) {
                                            onReconnectFolder()
                                        } else {
                                            onOpenFolderInspector()
                                        }
                                    },
                                    onDetachFolder = onDetachFolder,
                                    onMcpPillClick = onOpenMcpSettings,
                                )
                            }
                        }
                    } else if (state.destination == AppDestination.ACTIVE_CHAT && !state.isLoading) {
                        ResponsiveMaxWidthBox {
                            Surface(
                                shape = AgentMeshRadius.StarterCardShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(
                                    AgentMeshRadius.HairlineWidth,
                                    MaterialTheme.colorScheme.outlineVariant,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.chat_no_model_bar_prompt),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Button(
                                        onClick = { onNavigate(AppDestination.SETTINGS) },
                                        shape = AgentMeshRadius.PillShape,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.chat_no_model_bar_action),
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
            ) { innerPadding ->
                ResponsiveMaxWidthBox(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    val contentModifier = Modifier.fillMaxSize()
                    AnimatedContent(
                        targetState = state.destination,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(180)) togetherWith
                                fadeOut(animationSpec = tween(120))
                        },
                        label = "destination_transition",
                    ) { destination ->
                        when (destination) {
                            AppDestination.EMPTY_CHAT -> if (!state.isLoading) EmptyChatScreen(
                                starterPrompts = state.starterPrompts,
                                isIncognito = state.isIncognito,
                                onStarterClick = onStarterPromptClick,
                                hasAvailableModel = state.hasAvailableModel,
                                onboardingLocalModel = state.onboardingLocalModel,
                                availableRamGb = state.availableRamGb,
                                totalRamGb = state.totalRamGb,
                                onStartOpenRouterSignIn = onStartOpenRouterSignIn,
                                onDownloadLocalModel = onStartLocalModelDownload,
                                onCancelLocalModelDownload = onCancelLocalModelDownload,
                                onOpenSettings = { onNavigate(AppDestination.SETTINGS) },
                                modifier = contentModifier,
                            )
                            AppDestination.ACTIVE_CHAT -> ActiveChatScreen(
                                messages = state.displayedMessages,
                                isStreaming = state.isStreaming,
                                pendingApproval = state.pendingApproval,
                                onToolApprovalDecision = onToolApprovalDecision,
                                onToggleToolAccordion = onToggleToolAccordion,
                                onToggleThinkingAccordion = onToggleThinkingAccordion,
                                onCopyMessage = onCopyText,
                                onRegenerateLast = onRegenerateLast,
                                onShareMessage = onShareText,
                                onExportThreadMarkdown = onExportThreadMarkdown,
                                onEditUserMessage = onEditUserMessage,
                                onErrorAction = onErrorAction,
                                onSaveGeneratedImage = onSaveGeneratedImage,
                                onShareGeneratedImage = onShareGeneratedImage,
                                onReportMessage = { msg ->
                                    reportTargetOutput = msg.text.takeIf { it.isNotBlank() }
                                    reportTargetModel = msg.generatingModelLabel
                                    showReportSheet = true
                                },
                                modifier = contentModifier,
                            )
                            AppDestination.PLANNED_TASKS -> PlannedTasksScreen(
                                tasks = state.tasks,
                                activeTaskCount = state.activeTaskCount,
                                availableModels = state.models,
                                activeModelId = state.activeModelId,
                                availableMcpServers = state.mcpServers,
                                existingThreads = state.threads,
                                onToggleTask = onToggleTask,
                                onRunNow = onRunTaskNow,
                                onOpenThread = onSelectThread,
                                onSaveTask = onSaveTask,
                                onDeleteTask = onDeleteTask,
                                modifier = contentModifier,
                            )
                            AppDestination.SETTINGS -> SettingsScreen(
                                state = state,
                                onThemeModeChange = onThemeModeChange,
                                onToggleDynamicColor = onToggleDynamicColor,
                                onProseFontScaleChange = onProseFontScaleChange,
                                onContextTokenCapChange = onContextTokenCapChange,
                                onToggleOfflineMode = onToggleOfflineMode,
                                onConnectAndSaveProvider = onConnectAndSaveProvider,
                                onDeleteProvider = onDeleteProvider,
                                onClearProviderFormFeedback = onClearProviderFormFeedback,
                                onStartOpenRouterSignIn = onStartOpenRouterSignIn,
                                onOpenExternalUrl = onOpenExternalUrl,
                                onConsumePendingSettingsSheet = onConsumePendingSettingsSheet,
                                onToggleMcpServer = onToggleMcpServer,
                                onSaveRemoteMcpServer = onSaveRemoteMcpServer,
                                onUpdateMcpPermissionMode = onUpdateMcpPermissionMode,
                                onDeleteMcpServer = onDeleteMcpServer,
                                onClearMcpFormFeedback = onClearMcpFormFeedback,
                                onBrowserMaxStepsChange = onBrowserMaxStepsChange,
                                onBrowserPersistCookiesChange = onBrowserPersistCookiesChange,
                                onSelectLocalModel = onSelectModel,
                                onStartLocalModelDownload = onStartLocalModelDownload,
                                onCancelLocalModelDownload = onCancelLocalModelDownload,
                                onImportLocalModelClick = onImportLocalModelClick,
                                onDeleteLocalModel = onDeleteLocalModel,
                                onHuggingFaceTokenChange = onHuggingFaceTokenChange,
                                onVerifyHuggingFaceAccess = onVerifyHuggingFaceAccess,
                                onUpdateSystemPrompt = onUpdateSystemPrompt,
                                onExportAllData = onExportAllData,
                                onToggleAutoBackup = onToggleAutoBackup,
                                onChooseAutoBackupFolder = onChooseAutoBackupFolder,
                                onAutoBackupMaxSnapshotsChange = onAutoBackupMaxSnapshotsChange,
                                onToggleAutoBackupIncludeImages = onToggleAutoBackupIncludeImages,
                                onRunAutoBackupNow = onRunAutoBackupNow,
                                onClearQuarantine = onClearQuarantine,
                                onClearCache = onClearCache,
                                onWipeAllData = onWipeAllData,
                                onShowMessage = onShowMessage,
                                modifier = contentModifier,
                            )
                            AppDestination.ABOUT -> AboutScreen(
                                tipJarState = state.tipJarState,
                                onRefreshStoreProducts = onRefreshTipProducts,
                                onSelectTipProduct = onSelectTipProduct,
                                onDismissThankYou = onDismissTipThankYou,
                                onOpenExternalUrl = onOpenExternalUrl,
                                onReportAiOutput = {
                                    reportTargetOutput = null
                                    reportTargetModel = ""
                                    showReportSheet = true
                                },
                                modifier = contentModifier,
                            )
                        }
                    }
                }
            }
        }

        if (isExpanded) {
            PermanentNavigationDrawer(
                drawerContent = {
                    Row(modifier = Modifier.fillMaxHeight()) {
                        drawerContent()
                        VerticalDivider(
                            thickness = AgentMeshRadius.HairlineWidth,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                },
                content = mainScaffold,
            )
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                scrimColor = AgentMeshTheme.extendedColors.scrim,
                drawerContent = drawerContent,
                content = mainScaffold,
            )
        }

        if (state.browserSessionState.isSheetVisible && browserController != null) {
                DeviceBrowserSheet(
                    state = state.browserSessionState,
                    browserController = browserController,
                    onTakeOver = onTakeOverBrowser,
                    onResumeAgent = onResumeBrowserAgent,
                    onStopAndClose = onStopAndCloseBrowser,
                    onHideSheet = onHideBrowserSheet,
                    onResolveDomainApproval = onResolveBrowserDomainApproval,
                )
            }

            if (state.showModelSelectorSheet) {
                ModelSelectorSheet(
                    models = state.models,
                    activeModelId = state.activeModelId,
                    offlineMode = state.offlineMode,
                    availableRamGb = state.availableRamGb,
                    totalRamGb = state.totalRamGb,
                    extendedThinkingEnabled = state.extendedThinkingEnabled,
                    mcpToolsEnabled = state.mcpToolsEnabled,
                    onSelectModel = { id ->
                        onSelectModel(id)
                        onSetModelSelectorVisible(false)
                    },
                    onToggleExtendedThinking = onToggleExtendedThinking,
                    onToggleMcpTools = onToggleMcpTools,
                    onDismiss = { onSetModelSelectorVisible(false) },
                )
            }

            if (showAttachmentSheet) {
                AttachmentSheet(
                    attachedFolderName = state.attachedFolder?.displayName,
                    onPickPhotos = onPickPhotos,
                    onTakePhoto = onTakePhoto,
                    onPickDocument = onPickDocument,
                    onPickFolder = onPickFolder,
                    onDismiss = onDismissAttachmentSheet,
                )
            }

            if (showImageOptionsSheet && state.activeModel.supportsImageGeneration) {
                ImageOptionsBottomSheet(
                    options = state.imageGenerationOptions,
                    canToggleImageOutput = state.activeModel.canToggleImageOutput,
                    onToggleEnabled = onToggleImageGeneration,
                    onSelectAspectRatio = onSelectImageAspectRatio,
                    onDismiss = { showImageOptionsSheet = false },
                )
            }

            val backupPromptMode = state.pendingBackupPrompt
            if (backupPromptMode != null) {
                BackupImagesChoiceDialog(
                    mode = backupPromptMode,
                    summary = state.generatedImagesSummary,
                    initialIncludeImages = state.autoBackupIncludeImages,
                    onConfirm = onConfirmBackupPrompt,
                    onDismiss = onDismissBackupPrompt,
                )
            }

            val trustPrompt = state.pendingFolderTrustPrompt
            if (trustPrompt != null) {
                FolderTrustDialog(
                    summary = trustPrompt,
                    activeModelShortName = state.activeModel.shortName.takeIf { state.activeModel.id.isNotBlank() },
                    activeModelSupportsTools = state.activeModel.id.isBlank() ||
                        WorkspacePathPolicy.modelSupportsToolCalling(state.activeModel.id),
                    onTrustFolder = { onConfirmFolderTrust(true) },
                    onOpenReadOnly = { onConfirmFolderTrust(false) },
                    onCancel = onCancelFolderTrust,
                )
            }

            val inspectedFolder = state.attachedFolder
            if (state.showFolderInspectorSheet && inspectedFolder != null) {
                FolderInspectorSheet(
                    folder = inspectedFolder,
                    inspection = state.attachedFolderInspection,
                    onAccessModeChange = onSetFolderAccessMode,
                    onLoadAgentsMdChange = onSetFolderLoadAgentsMd,
                    onReconnectFolder = onReconnectFolder,
                    onChangeFolder = onPickFolder,
                    onDetachFolder = onDetachFolder,
                    onDismiss = onCloseFolderInspector,
                )
            }

            if (showReportSheet) {
                ReportAiOutputSheet(
                    hasReplyExcerpt = !reportTargetOutput.isNullOrBlank(),
                    onSubmit = { _, reasonLabel, note, includeOutput ->
                        val excerpt = if (includeOutput) reportTargetOutput else null
                        showReportSheet = false
                        reportTargetOutput = null
                        onSubmitAiOutputReport(reasonLabel, note, excerpt, reportTargetModel)
                    },
                    onDismiss = {
                        showReportSheet = false
                        reportTargetOutput = null
                    },
                )
            }
    }
}

private fun copyToClipboard(context: Context, text: String, isSensitive: Boolean) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val clip = ClipData.newPlainText(AppText.get(R.string.app_name), text)
    if (isSensitive) {
        val extras = PersistableBundle().apply {
            val key = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ClipDescription.EXTRA_IS_SENSITIVE
            } else {
                "android.content.extra.IS_SENSITIVE"
            }
            putBoolean(key, true)
        }
        clip.description.extras = extras
    }
    cm.setPrimaryClip(clip)
}

@Preview(name = "Active Chat — Light", showSystemUi = true)
@Composable
fun ActiveChatLightPreview() {
    AgentMeshShell(state = AppUiState(destination = AppDestination.ACTIVE_CHAT, themeMode = ThemeMode.LIGHT))
}

@Preview(name = "Active Chat — Dark", showSystemUi = true)
@Composable
fun ActiveChatDarkPreview() {
    AgentMeshShell(state = AppUiState(destination = AppDestination.ACTIVE_CHAT, themeMode = ThemeMode.DARK))
}

@Preview(name = "Empty Chat — Light", showSystemUi = true)
@Composable
fun EmptyChatLightPreview() {
    AgentMeshShell(state = AppUiState(destination = AppDestination.EMPTY_CHAT, themeMode = ThemeMode.LIGHT))
}

@Preview(name = "Planned Tasks — Light", showSystemUi = true)
@Composable
fun PlannedTasksLightPreview() {
    AgentMeshShell(state = AppUiState(destination = AppDestination.PLANNED_TASKS, themeMode = ThemeMode.LIGHT))
}

@Preview(name = "Settings — Dark", showSystemUi = true)
@Composable
fun SettingsDarkPreview() {
    AgentMeshShell(state = AppUiState(destination = AppDestination.SETTINGS, themeMode = ThemeMode.DARK))
}

@Preview(name = "About — Light", showSystemUi = true)
@Composable
fun AboutLightPreview() {
    AgentMeshShell(state = AppUiState(destination = AppDestination.ABOUT, themeMode = ThemeMode.LIGHT))
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
