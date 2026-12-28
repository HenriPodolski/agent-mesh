package com.webjected.agentmesh.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.model.ThemeMode
import com.webjected.agentmesh.ui.model.AppUiState
import com.webjected.agentmesh.ui.model.ByokPreset
import com.webjected.agentmesh.ui.model.McpPermissionMode
import com.webjected.agentmesh.ui.model.ModelRuntime
import com.webjected.agentmesh.ui.theme.AgentMeshMonoStyles
import com.webjected.agentmesh.ui.theme.AgentMeshRadius
import kotlin.math.roundToInt

private enum class SettingsSheetType {
    BYOK,
    MCP,
    LOCAL_MODELS,
    SYSTEM_PROMPT,
}

@Composable
fun SettingsScreen(
    state: AppUiState,
    onThemeModeChange: (ThemeMode) -> Unit,
    onToggleDynamicColor: () -> Unit,
    onProseFontScaleChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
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
        modifier = modifier.fillMaxSize(),
    ) {
        item(key = "group_models") {
            SettingsGroup(title = stringResource(R.string.settings_group_models)) {
                SettingsNavItem(
                    title = stringResource(R.string.settings_byok_title),
                    subtitle = if (providerCount == 0) {
                        stringResource(R.string.settings_byok_empty)
                    } else {
                        pluralStringResource(
                            R.plurals.settings_byok_configured,
                            providerCount,
                            providerCount,
                            state.byokProviders.joinToString(", ") { it.name },
                        )
                    },
                    onClick = { activeSheet = SettingsSheetType.BYOK },
                )
                SettingsHairline()
                SettingsNavItem(
                    title = stringResource(R.string.settings_mcp_title),
                    subtitle = pluralStringResource(
                        R.plurals.settings_mcp_subtitle,
                        state.enabledMcpCount,
                        state.enabledMcpCount,
                    ),
                    onClick = { activeSheet = SettingsSheetType.MCP },
                )
                SettingsHairline()
                SettingsNavItem(
                    title = stringResource(R.string.settings_local_models_title),
                    subtitle = pluralStringResource(
                        R.plurals.settings_local_models_subtitle,
                        installedLocalCount,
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
                .imePadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_system_prompt_title),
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
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.settings_system_prompt_save))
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
            modifier = Modifier
                .padding(start = 8.dp, bottom = 8.dp)
                .semantics { heading() },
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
            .heightIn(min = 48.dp)
            .toggleable(
                value = checked,
                onValueChange = onCheckedChange,
                role = Role.Switch,
            )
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
            onCheckedChange = null,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}


