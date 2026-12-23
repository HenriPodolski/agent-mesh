package com.webjected.agentmesh.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.local.llm.LocalBackendStatus
import com.webjected.agentmesh.data.local.llm.LocalRuntimeStatus
import com.webjected.agentmesh.ui.components.AgentMeshOutlinedTextField
import com.webjected.agentmesh.ui.model.AppUiState
import com.webjected.agentmesh.ui.model.ByokPreset
import com.webjected.agentmesh.ui.model.ByokProviderUi
import com.webjected.agentmesh.ui.model.HfAuthFeedback
import com.webjected.agentmesh.ui.model.McpFormFeedback
import com.webjected.agentmesh.ui.model.McpPermissionMode
import com.webjected.agentmesh.ui.model.McpServerUi
import com.webjected.agentmesh.ui.model.ModelOptionUi
import com.webjected.agentmesh.ui.model.ModelRuntime
import com.webjected.agentmesh.ui.model.ProviderFormFeedback
import com.webjected.agentmesh.ui.theme.AgentMeshMonoStyles
import com.webjected.agentmesh.ui.theme.AgentMeshRadius
import com.webjected.agentmesh.ui.theme.AgentMeshTheme
import com.webjected.agentmesh.ui.theme.ThemeMode
import kotlin.math.roundToInt

private enum class SettingsSheetType {
    BYOK,
    MCP,
    LOCAL_MODELS,
    SYSTEM_PROMPT,
}

private sealed interface ByokSheetView {
    data object List : ByokSheetView
    data object PickPreset : ByokSheetView
    data class Form(
        val preset: ByokPreset,
        val editing: ByokProviderUi? = null,
    ) : ByokSheetView
}

@Composable
fun SettingsScreen(
    state: AppUiState,
    onThemeModeChange: (ThemeMode) -> Unit,
    onToggleDynamicColor: () -> Unit,
    onProseFontScaleChange: (Float) -> Unit,
    onContextTokenCapChange: (Int) -> Unit = {},
    onToggleOfflineMode: () -> Unit,
    onConnectAndSaveProvider: (
        existingId: String?,
        preset: ByokPreset,
        displayName: String,
        rawBaseUrl: String,
        newApiKey: String?,
        forcedProviderType: String?,
        customModelId: String?,
        allowSelfSignedTls: Boolean,
        forceHttp11: Boolean,
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onDeleteProvider: (String) -> Unit = {},
    onClearProviderFormFeedback: () -> Unit = {},
    onStartOpenRouterSignIn: () -> Unit = {},
    onOpenExternalUrl: (String) -> Unit = {},
    onConsumePendingSettingsSheet: () -> Unit = {},
    onToggleMcpServer: (String) -> Unit,
    onSaveRemoteMcpServer: (
        existingId: String?,
        name: String,
        url: String,
        bearerToken: String?,
        permissionMode: McpPermissionMode,
    ) -> Unit = { _, _, _, _, _ -> },
    onUpdateMcpPermissionMode: (serverId: String, mode: McpPermissionMode) -> Unit = { _, _ -> },
    onDeleteMcpServer: (String) -> Unit = {},
    onClearMcpFormFeedback: () -> Unit = {},
    onBrowserMaxStepsChange: (Int) -> Unit = {},
    onBrowserPersistCookiesChange: (Boolean) -> Unit = {},
    onSelectLocalModel: (String) -> Unit,
    onStartLocalModelDownload: (modelId: String) -> Unit,
    onCancelLocalModelDownload: (modelId: String) -> Unit = {},
    onImportLocalModelClick: () -> Unit = {},
    onDeleteLocalModel: (modelId: String) -> Unit = {},
    onHuggingFaceTokenChange: (String) -> Unit,
    onVerifyHuggingFaceAccess: (modelId: String) -> Unit = {},
    onUpdateSystemPrompt: (String) -> Unit = {},
    onExportAllData: () -> Unit = {},
    onToggleAutoBackup: (Boolean) -> Unit = {},
    onChooseAutoBackupFolder: () -> Unit = {},
    onAutoBackupMaxSnapshotsChange: (Int) -> Unit = {},
    onToggleAutoBackupIncludeImages: (Boolean) -> Unit = {},
    onRunAutoBackupNow: () -> Unit = {},
    onClearQuarantine: () -> Unit = {},
    onClearCache: () -> Unit = {},
    onWipeAllData: () -> Unit = {},
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeSheet by remember { mutableStateOf<SettingsSheetType?>(null) }
    var showWipeConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(state.pendingSettingsSheet) {
        val requested = state.pendingSettingsSheet ?: return@LaunchedEffect
        activeSheet = when (requested) {
            "BYOK" -> SettingsSheetType.BYOK
            "MCP" -> SettingsSheetType.MCP
            "LOCAL_MODELS" -> SettingsSheetType.LOCAL_MODELS
            "SYSTEM_PROMPT" -> SettingsSheetType.SYSTEM_PROMPT
            else -> activeSheet
        }
        onConsumePendingSettingsSheet()
    }

    val providerCount = state.byokProviders.size
    val installedLocalCount = state.models.count { it.runtime == ModelRuntime.LOCAL && it.installed }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        item(key = "group_models") {
            SettingsGroup(title = stringResource(R.string.settings_group_models)) {
                SettingsNavItem(
                    title = stringResource(R.string.settings_byok_title),
                    subtitle = if (providerCount == 0) {
                        stringResource(R.string.settings_byok_empty)
                    } else {
                        stringResource(
                            R.string.settings_byok_configured,
                            providerCount,
                            state.byokProviders.joinToString(", ") { it.name },
                        )
                    },
                    onClick = { activeSheet = SettingsSheetType.BYOK },
                )
                SettingsHairline()
                SettingsNavItem(
                    title = stringResource(R.string.settings_mcp_title),
                    subtitle = stringResource(R.string.settings_mcp_subtitle, state.enabledMcpCount),
                    onClick = { activeSheet = SettingsSheetType.MCP },
                )
                SettingsHairline()
                SettingsNavItem(
                    title = stringResource(R.string.settings_local_models_title),
                    subtitle = stringResource(
                        R.string.settings_local_models_subtitle,
                        "%.1f".format(state.availableRamGb),
                        "%.0f".format(state.totalRamGb),
                        installedLocalCount,
                    ),
                    onClick = { activeSheet = SettingsSheetType.LOCAL_MODELS },
                )
                SettingsHairline()
                SettingsNavItem(
                    title = stringResource(R.string.settings_system_prompt_title),
                    subtitle = state.systemPrompt.ifBlank { stringResource(R.string.settings_system_prompt_subtitle) },
                    onClick = { activeSheet = SettingsSheetType.SYSTEM_PROMPT },
                )
            }
        }

        item(key = "group_appearance") {
            SettingsGroup(title = stringResource(R.string.settings_group_appearance)) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(
                        text = stringResource(R.string.settings_theme_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val modes = listOf(
                            ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
                            ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                            ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
                        )
                        modes.forEachIndexed { index, (mode, label) ->
                            SegmentedButton(
                                selected = state.themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }
                SettingsHairline()
                SettingsSwitchItem(
                    title = stringResource(R.string.settings_dynamic_color_title),
                    subtitle = stringResource(R.string.settings_dynamic_color_subtitle),
                    checked = state.dynamicColor,
                    onCheckedChange = { onToggleDynamicColor() },
                )
                SettingsHairline()
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_prose_scale_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${"%.1f".format(state.proseFontScale)}x",
                            style = AgentMeshMonoStyles.badge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Slider(
                        value = state.proseFontScale,
                        onValueChange = { raw ->
                            val snapped = (raw * 10f).roundToInt() / 10f
                            onProseFontScaleChange(snapped)
                        },
                        valueRange = 0.9f..1.3f,
                        steps = 3,
                    )
                }
                SettingsHairline()
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_context_cap_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (state.contextTokenCap == 0) {
                                stringResource(R.string.status_auto)
                            } else {
                                "${state.contextTokenCap / 1024}K"
                            },
                            style = AgentMeshMonoStyles.badge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.settings_context_cap_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val autoLabel = stringResource(R.string.status_auto)
                    val capOptions = listOf(
                        0 to autoLabel,
                        4096 to "4K",
                        8192 to "8K",
                        16384 to "16K",
                        32768 to "32K",
                        65536 to "64K",
                        131072 to "128K",
                    )
                    val glacierChipColors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        capOptions.forEach { (capValue, label) ->
                            FilterChip(
                                selected = state.contextTokenCap == capValue,
                                onClick = { onContextTokenCapChange(capValue) },
                                colors = glacierChipColors,
                                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                            )
                        }
                    }
                }
                SettingsHairline()
                SettingsSwitchItem(
                    title = stringResource(R.string.settings_simulate_offline_title),
                    subtitle = stringResource(
                        if (state.isDeviceOnline) R.string.settings_offline_online_sub else R.string.settings_offline_offline_sub,
                    ),
                    checked = state.simulateOfflineMode,
                    onCheckedChange = { onToggleOfflineMode() },
                )
            }
        }

        item(key = "group_privacy") {
            SettingsGroup(title = stringResource(R.string.settings_group_privacy)) {
                SettingsNavItem(
                    title = stringResource(R.string.settings_export_title),
                    subtitle = stringResource(R.string.settings_export_subtitle),
                    onClick = onExportAllData,
                )
                SettingsHairline()
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_autobackup_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val folderSummary = when {
                                state.autoBackupFolderLabel.isNotBlank() && state.lastAutoBackupLabel.isNotBlank() ->
                                    stringResource(
                                        R.string.settings_autobackup_folder_last_sub,
                                        state.autoBackupFolderLabel,
                                        state.lastAutoBackupLabel,
                                    )
                                state.autoBackupFolderLabel.isNotBlank() ->
                                    stringResource(
                                        R.string.settings_autobackup_folder_sub,
                                        state.autoBackupFolderLabel,
                                    )
                                else -> stringResource(R.string.settings_autobackup_empty_sub)
                            }
                            Text(
                                text = folderSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = state.autoBackupEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && state.autoBackupFolderLabel.isBlank()) {
                                    onChooseAutoBackupFolder()
                                } else {
                                    onToggleAutoBackup(enabled)
                                }
                            },
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedButton(
                            onClick = onChooseAutoBackupFolder,
                            shape = AgentMeshRadius.PillShape,
                        ) {
                            Text(
                                text = stringResource(
                                    if (state.autoBackupFolderLabel.isBlank()) {
                                        R.string.settings_autobackup_choose_folder
                                    } else {
                                        R.string.settings_autobackup_change_folder
                                    },
                                ),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        if (state.autoBackupFolderLabel.isNotBlank()) {
                            OutlinedButton(
                                onClick = onRunAutoBackupNow,
                                shape = AgentMeshRadius.PillShape,
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_autobackup_now),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val backupChipColors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(3, 5, 10).forEach { count ->
                            FilterChip(
                                selected = state.autoBackupMaxSnapshots == count,
                                onClick = { onAutoBackupMaxSnapshotsChange(count) },
                                colors = backupChipColors,
                                label = {
                                    Text(
                                        stringResource(R.string.settings_autobackup_keep_n, count),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_autobackup_include_images_title),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.settings_autobackup_include_images_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = state.autoBackupIncludeImages,
                            onCheckedChange = onToggleAutoBackupIncludeImages,
                        )
                    }
                }
                if (state.quarantinedRecordsCount > 0) {
                    SettingsHairline()
                    SettingsNavItem(
                        title = stringResource(R.string.settings_quarantine_title, state.quarantinedRecordsCount),
                        subtitle = stringResource(R.string.settings_quarantine_subtitle),
                        titleColor = MaterialTheme.colorScheme.tertiary,
                        onClick = onClearQuarantine,
                    )
                }
                SettingsHairline()
                SettingsNavItem(
                    title = stringResource(R.string.settings_clear_cache_title),
                    subtitle = stringResource(R.string.settings_clear_cache_subtitle),
                    onClick = onClearCache,
                )
                SettingsHairline()
                SettingsNavItem(
                    title = stringResource(R.string.settings_wipe_title),
                    subtitle = stringResource(R.string.settings_wipe_subtitle),
                    titleColor = MaterialTheme.colorScheme.error,
                    onClick = { showWipeConfirm = true },
                )
            }
        }

        item(key = "footer") {
            Text(
                text = stringResource(R.string.settings_footer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 16.dp),
            )
        }
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            title = { Text(stringResource(R.string.settings_wipe_dialog_title)) },
            text = {
                Text(stringResource(R.string.settings_wipe_dialog_body))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showWipeConfirm = false
                        onWipeAllData()
                    },
                ) {
                    Text(stringResource(R.string.settings_wipe_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showWipeConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    when (activeSheet) {
        SettingsSheetType.BYOK -> ByokProvidersSheet(
            providers = state.byokProviders,
            highlightedProviderId = state.highlightedProviderId,
            formFeedback = state.providerFormFeedback,
            onConnectAndSave = onConnectAndSaveProvider,
            onDeleteProvider = onDeleteProvider,
            onClearFeedback = onClearProviderFormFeedback,
            onStartOpenRouterSignIn = onStartOpenRouterSignIn,
            onOpenExternalUrl = onOpenExternalUrl,
            onDismiss = {
                onClearProviderFormFeedback()
                activeSheet = null
            },
        )
        SettingsSheetType.MCP -> McpServersSheet(
            servers = state.mcpServers,
            formFeedback = state.mcpFormFeedback,
            browserMaxSteps = state.browserMaxSteps,
            browserPersistCookies = state.browserPersistSessionCookies,
            onBrowserMaxStepsChange = onBrowserMaxStepsChange,
            onBrowserPersistCookiesChange = onBrowserPersistCookiesChange,
            onToggleServer = onToggleMcpServer,
            onSaveRemoteServer = onSaveRemoteMcpServer,
            onUpdatePermissionMode = onUpdateMcpPermissionMode,
            onDeleteServer = onDeleteMcpServer,
            onClearFeedback = onClearMcpFormFeedback,
            onDismiss = {
                onClearMcpFormFeedback()
                activeSheet = null
            },
        )
        SettingsSheetType.LOCAL_MODELS -> LocalModelsSheet(
            models = state.models.filter { it.runtime == ModelRuntime.LOCAL },
            activeModelId = state.activeModelId,
            availableRamGb = state.availableRamGb,
            totalRamGb = state.totalRamGb,
            localRuntimeStatus = state.localRuntimeStatus,
            huggingFaceToken = state.huggingFaceToken,
            hfAuthFeedback = state.hfAuthFeedback,
            onHuggingFaceTokenChange = onHuggingFaceTokenChange,
            onVerifyHuggingFaceAccess = onVerifyHuggingFaceAccess,
            onOpenExternalUrl = onOpenExternalUrl,
            onSelectModel = {
                onSelectLocalModel(it)
                activeSheet = null
            },
            onStartDownload = onStartLocalModelDownload,
            onCancelDownload = onCancelLocalModelDownload,
            onDeleteInstalledModel = onDeleteLocalModel,
            onImportLocalClick = onImportLocalModelClick,
            onDismiss = { activeSheet = null },
        )
        SettingsSheetType.SYSTEM_PROMPT -> SystemPromptSheet(
            currentPrompt = state.systemPrompt,
            onSave = {
                onUpdateSystemPrompt(it)
                activeSheet = null
            },
            onDismiss = { activeSheet = null },
        )
        null -> Unit
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ByokProvidersSheet(
    providers: List<ByokProviderUi>,
    highlightedProviderId: String?,
    formFeedback: ProviderFormFeedback,
    onConnectAndSave: (
        existingId: String?,
        preset: ByokPreset,
        displayName: String,
        rawBaseUrl: String,
        newApiKey: String?,
        forcedProviderType: String?,
        customModelId: String?,
        allowSelfSignedTls: Boolean,
        forceHttp11: Boolean,
    ) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onClearFeedback: () -> Unit,
    onStartOpenRouterSignIn: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var currentView by remember {
        val matching = highlightedProviderId?.let { targetId ->
            providers.firstOrNull { it.id == targetId }
        }
        mutableStateOf<ByokSheetView>(
            if (matching != null) {
                ByokSheetView.Form(
                    preset = presetForProviderId(matching.id),
                    editing = matching,
                )
            } else {
                ByokSheetView.List
            },
        )
    }
    var lastClosedNonce by remember { mutableIntStateOf(formFeedback.closeFormNonce) }

    // Return to the clean configured list whenever a save/connect/delete finishes successfully
    LaunchedEffect(formFeedback.closeFormNonce) {
        if (formFeedback.closeFormNonce != lastClosedNonce) {
            lastClosedNonce = formFeedback.closeFormNonce
            currentView = ByokSheetView.List
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = AgentMeshRadius.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            when (val view = currentView) {
                is ByokSheetView.List -> {
                    ByokConfiguredListView(
                        providers = providers,
                        onAddClick = {
                            onClearFeedback()
                            currentView = ByokSheetView.PickPreset
                        },
                        onEditProvider = { provider ->
                            onClearFeedback()
                            val preset = presetForProviderId(provider.id)
                            currentView = ByokSheetView.Form(preset = preset, editing = provider)
                        },
                    )
                }

                is ByokSheetView.PickPreset -> {
                    ByokPresetPickerView(
                        existingIds = providers.map { it.id }.toSet(),
                        onBack = { currentView = ByokSheetView.List },
                        onSelectPreset = { preset ->
                            onClearFeedback()
                            val existing = if (!preset.allowMultiple) {
                                providers.firstOrNull { it.id == preset.idPrefix }
                            } else {
                                null
                            }
                            currentView = ByokSheetView.Form(preset = preset, editing = existing)
                        },
                    )
                }

                is ByokSheetView.Form -> {
                    ByokProviderFormView(
                        preset = view.preset,
                        editing = view.editing,
                        feedback = formFeedback,
                        onBack = {
                            onClearFeedback()
                            currentView = if (view.editing != null) ByokSheetView.List else ByokSheetView.PickPreset
                        },
                        onSubmit = { name, url, apiKey, forcedType, customModel, selfSigned, http11 ->
                            onConnectAndSave(
                                view.editing?.id,
                                view.preset,
                                name,
                                url,
                                apiKey,
                                forcedType,
                                customModel,
                                selfSigned,
                                http11,
                            )
                        },
                        onDelete = { id -> onDeleteProvider(id) },
                        onStartOpenRouterSignIn = onStartOpenRouterSignIn,
                        onOpenExternalUrl = onOpenExternalUrl,
                    )
                }
            }
        }
    }
}

@Composable
private fun ByokConfiguredListView(
    providers: List<ByokProviderUi>,
    onAddClick: () -> Unit,
    onEditProvider: (ByokProviderUi) -> Unit,
) {
    val extended = AgentMeshTheme.extendedColors

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "BYOK Providers",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Button(
            onClick = onAddClick,
            shape = AgentMeshRadius.PillShape,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Add", style = MaterialTheme.typography.labelMedium)
        }
    }

    if (providers.isEmpty()) {
        Surface(
            shape = AgentMeshRadius.ListRowShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
            ) {
                Text(
                    text = "No providers set up yet",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Add OpenRouter (1-tap login), Anthropic, Google Gemini, OpenAI, or any custom LiteLLM / Ollama endpoint.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Button(
                    onClick = onAddClick,
                    shape = AgentMeshRadius.PillShape,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Provider")
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            providers.forEach { provider ->
                Surface(
                    onClick = { onEditProvider(provider) },
                    shape = AgentMeshRadius.ListRowShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        AgentMeshRadius.HairlineWidth,
                        MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = provider.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Surface(
                                    shape = AgentMeshRadius.BadgeShape,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    Text(
                                        text = provider.protocolLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = provider.baseUrl,
                                style = AgentMeshMonoStyles.jsonPayload,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(5.dp))
                            Surface(
                                shape = AgentMeshRadius.PillShape,
                                color = extended.successContainer,
                            ) {
                                Text(
                                    text = provider.statusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.success,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        OutlinedButton(
                            onClick = { onEditProvider(provider) },
                            shape = AgentMeshRadius.PillShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit ${provider.name}",
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Edit", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ByokPresetPickerView(
    existingIds: Set<String>,
    onBack: () -> Unit,
    onSelectPreset: (ByokPreset) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = "Add Provider",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }

    Text(
        text = "Choose a provider preset or connect any custom endpoint (auto-detects LiteLLM, Ollama, vLLM, OpenAI & Anthropic).",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ByokPreset.entries.forEach { preset ->
            val alreadyConfigured = !preset.allowMultiple && preset.idPrefix in existingIds
            Surface(
                onClick = { onSelectPreset(preset) },
                shape = AgentMeshRadius.ListRowShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    AgentMeshRadius.HairlineWidth,
                    MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = preset.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (alreadyConfigured) {
                                Surface(
                                    shape = AgentMeshRadius.BadgeShape,
                                    color = AgentMeshTheme.extendedColors.successContainer,
                                ) {
                                    Text(
                                        text = "Configured",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AgentMeshTheme.extendedColors.success,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = preset.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.ByokProviderFormView(
    preset: ByokPreset,
    editing: ByokProviderUi?,
    feedback: ProviderFormFeedback,
    onBack: () -> Unit,
    onSubmit: (
        name: String,
        url: String,
        apiKey: String?,
        forcedProviderType: String?,
        customModelId: String?,
        allowSelfSignedTls: Boolean,
        forceHttp11: Boolean,
    ) -> Unit,
    onDelete: (String) -> Unit,
    onStartOpenRouterSignIn: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    val isEditing = editing != null
    var displayName by remember(editing?.id, preset) { mutableStateOf(editing?.name ?: "") }
    var baseUrl by remember(editing?.id, preset) { mutableStateOf(editing?.baseUrl ?: preset.defaultBaseUrl) }
    var apiKey by remember(editing?.id, preset) { mutableStateOf("") }
    var showManualKeyForOpenRouter by remember(editing?.id, preset) { mutableStateOf(isEditing) }
    var showCustomUrlForPreset by remember(editing?.id, preset) {
        mutableStateOf(preset == ByokPreset.CUSTOM || isEditing)
    }
    var forcedType by remember(editing?.id, preset) {
        mutableStateOf<String?>(editing?.providerType ?: preset.fixedProtocol)
    }
    var customModelId by remember(editing?.id, preset) { mutableStateOf("") }
    var allowSelfSignedTls by remember(editing?.id, preset) { mutableStateOf(editing?.allowSelfSignedTls ?: false) }
    var forceHttp11 by remember(editing?.id, preset) { mutableStateOf(editing?.forceHttp11 ?: false) }
    var showAdvancedFallback by remember(editing?.id, preset) { mutableStateOf(false) }

    val revealFallback = showAdvancedFallback || feedback.showManualFallback || isEditing

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (isEditing) "Edit ${editing.name}" else "Add ${preset.title}",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (preset.consoleKeyUrl != null && preset != ByokPreset.OPENROUTER) {
            TextButton(onClick = { onOpenExternalUrl(preset.consoleKeyUrl) }) {
                Text("Get Key")
                Spacer(modifier = Modifier.width(3.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }

    // OpenRouter 1-Tap Sign-In (zero fields needed!)
    if (preset == ByokPreset.OPENROUTER) {
        Button(
            onClick = onStartOpenRouterSignIn,
            enabled = !feedback.isBusy,
            shape = AgentMeshRadius.PillShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Login,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isEditing) "Reconnect with OpenRouter" else "Sign in with OpenRouter (1-Tap)",
                style = MaterialTheme.typography.labelLarge,
            )
        }

        if (!showManualKeyForOpenRouter) {
            TextButton(
                onClick = { showManualKeyForOpenRouter = true },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text("Or paste an OpenRouter API key manually")
            }
        }
    }

    val showKeyAndUrlFields = preset != ByokPreset.OPENROUTER || showManualKeyForOpenRouter

    if (showKeyAndUrlFields) {
        // Endpoint URL (Primary field on Custom Endpoint, pre-filled on Edit, opt-in toggle on standard presets)
        if (showCustomUrlForPreset) {
            AgentMeshOutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = if (preset == ByokPreset.CUSTOM) "Endpoint URL" else "API Base URL",
                placeholder = "https://api.example.com/v1",
                supportingText = if (preset == ByokPreset.CUSTOM) {
                    "LiteLLM, Ollama, vLLM, or LAN proxy (e.g. http://192.168.1.10:4000)"
                } else {
                    "Override the default provider endpoint"
                },
                trailingIcon = if (preset.defaultBaseUrl.isNotBlank() && baseUrl.trim() != preset.defaultBaseUrl) {
                    {
                        IconButton(onClick = { baseUrl = preset.defaultBaseUrl }) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = "Reset to default URL",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    null
                },
                textStyle = AgentMeshMonoStyles.toolUri,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Next,
                ),
            )
        }

        // Single API Key field
        AgentMeshOutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = "API Key",
            placeholder = if (isEditing && editing.hasStoredKey) "••••••••••••••••" else "Paste API key",
            supportingText = when {
                isEditing && editing.hasStoredKey -> "Leave blank to keep your saved key"
                preset == ByokPreset.CUSTOM -> "Optional for local servers"
                else -> null
            },
            visualTransformation = PasswordVisualTransformation(),
            textStyle = AgentMeshMonoStyles.toolUri,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Next,
            ),
        )

        // Optional Display Name (only for Custom or when Editing)
        if (preset == ByokPreset.CUSTOM || isEditing) {
            AgentMeshOutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = "Display Name",
                placeholder = "e.g. Home Ollama",
                supportingText = "Optional — auto-named from endpoint if blank",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
        }

        if (!showCustomUrlForPreset) {
            TextButton(
                onClick = { showCustomUrlForPreset = true },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
            ) {
                Text("Use custom Base URL / proxy", style = MaterialTheme.typography.labelMedium)
            }
        }

        // Inline Error Banner (visible right inside the BottomSheet!)
        if (!feedback.errorMessage.isNullOrBlank()) {
            Surface(
                shape = AgentMeshRadius.CodeBlockShape,
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = feedback.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        // Manual Protocol & Model ID fallback (auto-revealed on Edit or if auto-detect fails)
        if (revealFallback) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "API FORMAT & MANUAL MODEL (OPTIONAL)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val options = listOf(
                        null to "Auto",
                        "OPENAI_COMPATIBLE" to "OpenAI",
                        "ANTHROPIC" to "Anthropic",
                    )
                    options.forEachIndexed { idx, (value, label) ->
                        SegmentedButton(
                            selected = forcedType == value,
                            onClick = { forcedType = value },
                            shape = SegmentedButtonDefaults.itemShape(idx, options.size),
                            label = { Text(label) },
                        )
                    }
                }
                AgentMeshOutlinedTextField(
                    value = customModelId,
                    onValueChange = { customModelId = it },
                    label = "Custom Model ID",
                    placeholder = "e.g. claude-sonnet-4-5",
                    supportingText = "Optional — provider model ID or LiteLLM alias",
                    textStyle = AgentMeshMonoStyles.toolUri,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Allow self-signed TLS (LAN)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Trust self-signed HTTPS certs on local/LAN hosts",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = allowSelfSignedTls,
                        onCheckedChange = { allowSelfSignedTls = it },
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Force HTTP/1.1",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Avoids HTTP/2 stream resets on long-context proxies",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = forceHttp11,
                        onCheckedChange = { forceHttp11 = it },
                    )
                }
            }
        } else if (preset == ByokPreset.CUSTOM) {
            TextButton(
                onClick = { showAdvancedFallback = true },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
            ) {
                Text("Advanced: protocol, TLS, HTTP/1.1 or model ID", style = MaterialTheme.typography.labelMedium)
            }
        }

        val canSubmit = !feedback.isBusy && (
            (preset == ByokPreset.CUSTOM && baseUrl.isNotBlank()) ||
                (preset != ByokPreset.CUSTOM && (apiKey.isNotBlank() || (isEditing && editing.hasStoredKey)))
            )

        Button(
            onClick = {
                onSubmit(
                    displayName,
                    baseUrl,
                    apiKey.takeIf { it.isNotBlank() },
                    forcedType,
                    customModelId.takeIf { it.isNotBlank() },
                    allowSelfSignedTls,
                    forceHttp11,
                )
            },
            enabled = canSubmit,
            shape = AgentMeshRadius.PillShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            if (feedback.isBusy) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Detecting & Fetching Models…", style = MaterialTheme.typography.labelLarge)
            } else {
                Text(
                    text = when {
                        isEditing -> "Save & Refresh Models"
                        preset == ByokPreset.CUSTOM -> "Connect & Auto-Detect"
                        else -> "Connect & Fetch Models"
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }

    if (isEditing) {
        TextButton(
            onClick = { onDelete(editing.id) },
            enabled = !feedback.isBusy,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Remove Provider", color = MaterialTheme.colorScheme.error)
        }
    }
}

private fun presetForProviderId(providerId: String): ByokPreset = when (providerId) {
    "openrouter" -> ByokPreset.OPENROUTER
    "anthropic" -> ByokPreset.ANTHROPIC
    "gemini" -> ByokPreset.GEMINI
    "openai" -> ByokPreset.OPENAI
    else -> ByokPreset.CUSTOM
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SystemPromptSheet(
    currentPrompt: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draft by remember(currentPrompt) { mutableStateOf(currentPrompt) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = AgentMeshRadius.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "Default System Prompt",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                minLines = 4,
                maxLines = 8,
                shape = AgentMeshRadius.CodeBlockShape,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { onSave(draft) },
                shape = AgentMeshRadius.PillShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text("Save System Prompt")
            }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        )
        Surface(
            shape = AgentMeshRadius.SettingsGroupShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsHairline() {
    HorizontalDivider(
        thickness = AgentMeshRadius.HairlineWidth,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun SettingsNavItem(
    title: String,
    subtitle: String,
    titleColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = titleColor,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SettingsSwitchItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

private sealed interface McpSheetView {
    data object List : McpSheetView
    data class Form(val editing: McpServerUi?) : McpSheetView
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun McpServersSheet(
    servers: List<McpServerUi>,
    formFeedback: McpFormFeedback,
    browserMaxSteps: Int,
    browserPersistCookies: Boolean,
    onBrowserMaxStepsChange: (Int) -> Unit,
    onBrowserPersistCookiesChange: (Boolean) -> Unit,
    onToggleServer: (String) -> Unit,
    onSaveRemoteServer: (
        existingId: String?,
        name: String,
        url: String,
        bearerToken: String?,
        permissionMode: McpPermissionMode,
    ) -> Unit,
    onUpdatePermissionMode: (serverId: String, mode: McpPermissionMode) -> Unit,
    onDeleteServer: (String) -> Unit,
    onClearFeedback: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val extended = AgentMeshTheme.extendedColors
    var currentView by remember { mutableStateOf<McpSheetView>(McpSheetView.List) }
    var lastClosedNonce by remember { mutableIntStateOf(formFeedback.closeFormNonce) }

    LaunchedEffect(formFeedback.closeFormNonce) {
        if (formFeedback.closeFormNonce != lastClosedNonce) {
            lastClosedNonce = formFeedback.closeFormNonce
            currentView = McpSheetView.List
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = AgentMeshRadius.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            when (val view = currentView) {
                is McpSheetView.List -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.mcp_sheet_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Button(
                            onClick = {
                                onClearFeedback()
                                currentView = McpSheetView.Form(editing = null)
                            },
                            shape = AgentMeshRadius.PillShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.action_add), style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    servers.forEach { server ->
                        Surface(
                            onClick = {
                                onClearFeedback()
                                currentView = McpSheetView.Form(editing = server)
                            },
                            shape = AgentMeshRadius.ListRowShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                AgentMeshRadius.HairlineWidth,
                                MaterialTheme.colorScheme.outlineVariant,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (server.enabled) extended.success else MaterialTheme.colorScheme.outline,
                                                ),
                                        )
                                        Text(
                                            text = server.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        Surface(
                                            shape = AgentMeshRadius.BadgeShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        ) {
                                            Text(
                                                text = pluralStringResource(R.plurals.mcp_tools_count, server.toolCount, server.toolCount),
                                                style = AgentMeshMonoStyles.badge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = server.url,
                                        style = AgentMeshMonoStyles.jsonPayload,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(R.string.mcp_tap_to_configure, server.permissionMode.label),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = server.enabled,
                                    onCheckedChange = { onToggleServer(server.id) },
                                )
                            }
                        }
                    }
                }

                is McpSheetView.Form -> {
                    McpServerFormView(
                        editing = view.editing,
                        feedback = formFeedback,
                        browserMaxSteps = browserMaxSteps,
                        browserPersistCookies = browserPersistCookies,
                        onBrowserMaxStepsChange = onBrowserMaxStepsChange,
                        onBrowserPersistCookiesChange = onBrowserPersistCookiesChange,
                        onBack = {
                            onClearFeedback()
                            currentView = McpSheetView.List
                        },
                        onSaveRemote = { name, url, token, mode ->
                            onSaveRemoteServer(view.editing?.id, name, url, token, mode)
                        },
                        onUpdateBuiltInMode = { id, mode ->
                            onUpdatePermissionMode(id, mode)
                            currentView = McpSheetView.List
                        },
                        onDelete = { id -> onDeleteServer(id) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.McpServerFormView(
    editing: McpServerUi?,
    feedback: McpFormFeedback,
    browserMaxSteps: Int,
    browserPersistCookies: Boolean,
    onBrowserMaxStepsChange: (Int) -> Unit,
    onBrowserPersistCookiesChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSaveRemote: (name: String, url: String, bearerToken: String?, mode: McpPermissionMode) -> Unit,
    onUpdateBuiltInMode: (serverId: String, mode: McpPermissionMode) -> Unit,
    onDelete: (String) -> Unit,
) {
    val isBuiltIn = editing?.isBuiltIn == true
    var url by remember(editing?.id) { mutableStateOf(editing?.url ?: "") }
    var bearerToken by remember(editing?.id) { mutableStateOf("") }
    var name by remember(editing?.id) { mutableStateOf(editing?.name ?: "") }
    var permissionMode by remember(editing?.id) {
        mutableStateOf(editing?.permissionMode ?: McpPermissionMode.AUTO_READ_ONLY)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = when {
                isBuiltIn -> editing.name
                editing != null -> "Edit ${editing.name}"
                else -> "Add MCP Server"
            },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }

    if (!isBuiltIn) {
        AgentMeshOutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = "Server URL",
            placeholder = "https://mcp.example.com/mcp",
            supportingText = "Streamable HTTP (/mcp) or SSE (/sse), including LAN URLs",
            textStyle = AgentMeshMonoStyles.toolUri,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Next,
            ),
        )

        AgentMeshOutlinedTextField(
            value = bearerToken,
            onValueChange = { bearerToken = it },
            label = "Bearer Token",
            placeholder = if (editing?.hasStoredToken == true) "••••••••••••••••" else "Paste token",
            supportingText = if (editing?.hasStoredToken == true) {
                "Leave blank to keep your saved token"
            } else {
                "Optional Authorization header token"
            },
            visualTransformation = PasswordVisualTransformation(),
            textStyle = AgentMeshMonoStyles.toolUri,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Next,
            ),
        )

        if (editing != null || name.isNotBlank()) {
            AgentMeshOutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = "Display Name",
                placeholder = "e.g. Work Docs MCP",
                supportingText = "Optional",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
        }
    } else {
        Text(
            text = editing.url,
            style = AgentMeshMonoStyles.jsonPayload,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.mcp_policy_title),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val options = listOf(
                McpPermissionMode.AUTO_READ_ONLY to stringResource(R.string.mcp_policy_readonly),
                McpPermissionMode.ALWAYS_ASK to stringResource(R.string.mcp_policy_always_ask),
                McpPermissionMode.FULL_AUTO to stringResource(R.string.mcp_policy_full_auto),
            )
            options.forEachIndexed { idx, (mode, label) ->
                SegmentedButton(
                    selected = permissionMode == mode,
                    onClick = { permissionMode = mode },
                    shape = SegmentedButtonDefaults.itemShape(idx, options.size),
                    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }

    if (editing?.id == com.webjected.agentmesh.data.mcp.LocalMcpToolProvider.SERVER_DEVICE_BROWSER) {
        Surface(
            shape = AgentMeshRadius.ListRowShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                AgentMeshRadius.HairlineWidth,
                MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(14.dp),
            ) {
                Text(
                    text = stringResource(R.string.mcp_browser_guardrails_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.mcp_browser_step_cap, browserMaxSteps),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val stepChipColors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(5, 10, 15, 20).forEach { steps ->
                            FilterChip(
                                selected = browserMaxSteps == steps,
                                onClick = { onBrowserMaxStepsChange(steps) },
                                colors = stepChipColors,
                                label = { Text("$steps", style = MaterialTheme.typography.labelMedium) },
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.mcp_browser_keep_cookies_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.mcp_browser_keep_cookies_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = browserPersistCookies,
                        onCheckedChange = onBrowserPersistCookiesChange,
                    )
                }
            }
        }
    }

    if (!feedback.errorMessage.isNullOrBlank()) {
        Surface(
            shape = AgentMeshRadius.CodeBlockShape,
            color = MaterialTheme.colorScheme.errorContainer,
            border = BorderStroke(
                AgentMeshRadius.HairlineWidth,
                MaterialTheme.colorScheme.error.copy(alpha = 0.5f),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = feedback.errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(12.dp),
            )
        }
    }

    Button(
        onClick = {
            if (isBuiltIn) {
                onUpdateBuiltInMode(editing.id, permissionMode)
            } else {
                onSaveRemote(name, url, bearerToken.takeIf { it.isNotBlank() }, permissionMode)
            }
        },
        enabled = !feedback.isBusy && (isBuiltIn || url.isNotBlank()),
        shape = AgentMeshRadius.PillShape,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
    ) {
        if (feedback.isBusy) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Connecting & Discovering Tools…")
        } else {
            Text(
                text = when {
                    isBuiltIn -> stringResource(R.string.mcp_save_policy)
                    editing != null -> "Save & Refresh Tools"
                    else -> "Connect & Discover Tools"
                },
            )
        }
    }

    if (editing != null && !isBuiltIn) {
        TextButton(
            onClick = { onDelete(editing.id) },
            enabled = !feedback.isBusy,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Remove MCP Server", color = MaterialTheme.colorScheme.error)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalModelsSheet(
    models: List<ModelOptionUi>,
    activeModelId: String,
    availableRamGb: Float,
    totalRamGb: Float,
    localRuntimeStatus: LocalRuntimeStatus,
    huggingFaceToken: String,
    hfAuthFeedback: HfAuthFeedback,
    onHuggingFaceTokenChange: (String) -> Unit,
    onVerifyHuggingFaceAccess: (String) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onSelectModel: (String) -> Unit,
    onStartDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteInstalledModel: (String) -> Unit,
    onImportLocalClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val installed = models.filter { it.installed }
    val downloadable = models.filterNot { it.installed }
    var selectedDownloadId by remember { mutableStateOf(downloadable.firstOrNull()?.id) }
    val selectedDownload = downloadable.firstOrNull { it.id == selectedDownloadId }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = AgentMeshRadius.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "Local On-Device Models",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Surface(
                shape = AgentMeshRadius.ListRowShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    AgentMeshRadius.HairlineWidth,
                    MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Device Memory",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${"%.1f".format(availableRamGb)} / ${"%.0f".format(totalRamGb)} GB RAM available",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val usedFraction = ((totalRamGb - availableRamGb) / totalRamGb).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { usedFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(AgentMeshRadius.PillShape),
                    )
                }
            }

            if (localRuntimeStatus.backend == LocalBackendStatus.CPU_FALLBACK) {
                Surface(
                    shape = AgentMeshRadius.ListRowShape,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                    border = BorderStroke(
                        AgentMeshRadius.HairlineWidth,
                        MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.local_models_cpu_fallback_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            text = localRuntimeStatus.fallbackReason
                                ?: "GPU/NPU acceleration is unsupported or failed on this device; running on CPU.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            } else if (localRuntimeStatus.backend == LocalBackendStatus.GPU) {
                Surface(
                    shape = AgentMeshRadius.BadgeShape,
                    color = AgentMeshTheme.extendedColors.successContainer,
                ) {
                    Text(
                        text = "Hardware acceleration: GPU active",
                        style = MaterialTheme.typography.labelSmall,
                        color = AgentMeshTheme.extendedColors.success,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            if (installed.isNotEmpty()) {
                Text(
                    text = "INSTALLED (LITERT-LM)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                installed.forEach { model ->
                    Surface(
                        shape = AgentMeshRadius.ListRowShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            AgentMeshRadius.HairlineWidth,
                            MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(14.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = model.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${model.quantization} · ${model.ramLabel} · ${model.speedOrLatency}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    onClick = { onSelectModel(model.id) },
                                    shape = AgentMeshRadius.PillShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        text = if (activeModelId == model.id) "Loaded" else "Load",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteInstalledModel(model.id) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete ${model.name}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (downloadable.isNotEmpty()) {
                Text(
                    text = "AVAILABLE TO DOWNLOAD",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                downloadable.forEach { model ->
                    val isPreselected = model.id == selectedDownloadId
                    Surface(
                        onClick = { selectedDownloadId = model.id },
                        shape = AgentMeshRadius.ListRowShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            width = if (isPreselected) 1.dp else AgentMeshRadius.HairlineWidth,
                            color = if (isPreselected) {
                                AgentMeshTheme.extendedColors.glacierAccent
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = model.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        if (model.compatibilityLabel != null) {
                                            val isRecommended = model.compatibilityLabel == "Recommended"
                                            Surface(
                                                shape = AgentMeshRadius.BadgeShape,
                                                color = if (isRecommended) {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceContainer
                                                },
                                            ) {
                                                Text(
                                                    text = if (isRecommended) {
                                                        stringResource(R.string.local_models_recommended_badge)
                                                    } else {
                                                        model.compatibilityLabel
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isRecommended) {
                                                        MaterialTheme.colorScheme.onPrimaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "${model.quantization} · ${model.sizeLabel} · ${model.ramLabel}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                val needsToken = model.requiresAuth && huggingFaceToken.isBlank()
                                if (model.isDownloading) {
                                    OutlinedButton(
                                        onClick = { onCancelDownload(model.id) },
                                        shape = AgentMeshRadius.PillShape,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = "Cancel ${(model.downloadProgress * 100).roundToInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            selectedDownloadId = model.id
                                            onStartDownload(model.id)
                                        },
                                        enabled = !needsToken,
                                        shape = AgentMeshRadius.PillShape,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = "Download",
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }

                            if (model.isDownloading) {
                                Spacer(modifier = Modifier.height(10.dp))
                                LinearProgressIndicator(
                                    progress = { model.downloadProgress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(AgentMeshRadius.PillShape),
                                )
                            } else if (!model.downloadError.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = model.downloadError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }

                if (selectedDownload != null && selectedDownload.requiresAuth) {
                    val source = selectedDownload.authSourceLabel ?: "Provider"
                    Surface(
                        shape = AgentMeshRadius.ListRowShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(
                            AgentMeshRadius.HairlineWidth,
                            AgentMeshTheme.extendedColors.glacierAccent,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(14.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Key,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "$source Authentication Required",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            Text(
                                text = stringResource(R.string.local_models_hf_token_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            AgentMeshOutlinedTextField(
                                value = huggingFaceToken,
                                onValueChange = onHuggingFaceTokenChange,
                                label = "$source Access Token",
                                placeholder = "hf_••••••••",
                                visualTransformation = PasswordVisualTransformation(),
                                textStyle = AgentMeshMonoStyles.toolUri,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    autoCorrectEnabled = false,
                                    imeAction = ImeAction.Done,
                                ),
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                FilledTonalButton(
                                    onClick = { onVerifyHuggingFaceAccess(selectedDownload.id) },
                                    enabled = huggingFaceToken.isNotBlank() && !hfAuthFeedback.isBusy,
                                    shape = AgentMeshRadius.PillShape,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    if (hfAuthFeedback.isBusy) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(R.string.local_models_verifying),
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    } else {
                                        Text(
                                            text = stringResource(R.string.local_models_verify_access),
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                val repoPageUrl = selectedDownload.repoPageUrl
                                if (!repoPageUrl.isNullOrBlank()) {
                                    OutlinedButton(
                                        onClick = { onOpenExternalUrl(repoPageUrl) },
                                        shape = AgentMeshRadius.PillShape,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(R.string.local_models_open_license),
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            if (!hfAuthFeedback.message.isNullOrBlank()) {
                                Text(
                                    text = hfAuthFeedback.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (hfAuthFeedback.isSuccess == true) {
                                        AgentMeshTheme.extendedColors.success
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                )
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onImportLocalClick,
                shape = AgentMeshRadius.PillShape,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.UploadFile,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Import local .litertlm model file")
            }
        }
    }
}
