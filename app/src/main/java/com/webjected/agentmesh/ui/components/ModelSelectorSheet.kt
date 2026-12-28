package com.webjected.agentmesh.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.local.llm.RamCompatibility
import com.webjected.agentmesh.ui.model.ModelOptionUi
import com.webjected.agentmesh.ui.model.ModelRuntime
import com.webjected.agentmesh.ui.theme.AgentMeshMonoStyles
import com.webjected.agentmesh.ui.theme.AgentMeshRadius
import com.webjected.agentmesh.ui.theme.AgentMeshTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSelectorSheet(
    models: List<ModelOptionUi>,
    activeModelId: String,
    offlineMode: Boolean,
    availableRamGb: Float = 0f,
    totalRamGb: Float = 0f,
    extendedThinkingEnabled: Boolean = false,
    mcpToolsEnabled: Boolean = false,
    onSelectModel: (String) -> Unit,
    onToggleExtendedThinking: () -> Unit = {},
    onToggleMcpTools: () -> Unit = {},
    onDismiss: () -> Unit,
    showChatOptions: Boolean = true,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    var selectedProvider by remember { mutableStateOf<String?>(null) }
    var imageOnlyFilter by remember { mutableStateOf(false) }
    var pendingTightRamModel by remember { mutableStateOf<ModelOptionUi?>(null) }

    val hasAnyImageModels = remember(models) {
        models.any { it.supportsImageGeneration }
    }

    val providerNames = remember(models) {
        models
            .filter { it.runtime == ModelRuntime.BYOK }
            .map { it.provider }
            .distinct()
    }

    val filteredInstalledLocal = remember(models, activeModelId, searchQuery, selectedProvider, imageOnlyFilter) {
        if (selectedProvider != null || imageOnlyFilter) {
            emptyList()
        } else {
            val q = searchQuery.trim()
            models
                .filter { m ->
                    m.runtime == ModelRuntime.LOCAL && m.installed &&
                        (q.isEmpty() || m.name.contains(q, true) || m.provider.contains(q, true))
                }
                .sortedByDescending { it.id == activeModelId }
        }
    }

    val filteredCloudByok = remember(models, activeModelId, searchQuery, selectedProvider, imageOnlyFilter) {
        val q = searchQuery.trim()
        models
            .filter { m ->
                m.runtime == ModelRuntime.BYOK &&
                    (selectedProvider == null || m.provider == selectedProvider) &&
                    (!imageOnlyFilter || m.supportsImageGeneration) &&
                    (
                        q.isEmpty() ||
                            m.name.contains(q, true) ||
                            m.shortName.contains(q, true) ||
                            m.provider.contains(q, true)
                        )
            }
            .sortedByDescending { it.id == activeModelId }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = AgentMeshRadius.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.models_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                    shape = AgentMeshRadius.PillShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Text(
                        text = if (offlineMode) {
                            stringResource(R.string.models_offline_mode)
                        } else {
                            stringResource(R.string.models_cloud_count, filteredCloudByok.size)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val glacierChipColors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                selectedLeadingIconColor = MaterialTheme.colorScheme.primary,
            )
            if (showChatOptions) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FilterChip(
                        selected = extendedThinkingEnabled,
                        onClick = onToggleExtendedThinking,
                        colors = glacierChipColors,
                        label = { Text(stringResource(R.string.models_extended_thinking)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                    FilterChip(
                        selected = mcpToolsEnabled,
                        onClick = onToggleMcpTools,
                        colors = glacierChipColors,
                        label = { Text(stringResource(R.string.models_mcp_tools)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Build,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
            }

            // Instant model search bar
            Surface(
                shape = AgentMeshRadius.CodeBlockShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    AgentMeshRadius.HairlineWidth,
                    MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = stringResource(R.string.models_search_placeholder),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_clear_search),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            if (providerNames.size > 1 || hasAnyImageModels) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    if (providerNames.size > 1) {
                        FilterChip(
                            selected = selectedProvider == null && !imageOnlyFilter,
                            onClick = {
                                selectedProvider = null
                                imageOnlyFilter = false
                            },
                            label = { Text(stringResource(R.string.models_filter_all)) },
                        )
                    }
                    if (hasAnyImageModels) {
                        FilterChip(
                            selected = imageOnlyFilter,
                            onClick = { imageOnlyFilter = !imageOnlyFilter },
                            colors = glacierChipColors,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Image,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                )
                            },
                            label = { Text(stringResource(R.string.models_filter_image)) },
                        )
                    }
                    if (providerNames.size > 1) {
                        providerNames.forEach { provider ->
                            FilterChip(
                                selected = selectedProvider == provider,
                                onClick = {
                                    selectedProvider = if (selectedProvider == provider) null else provider
                                },
                                label = { Text(provider) },
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                if (filteredInstalledLocal.isNotEmpty()) {
                    item(key = "header_local", contentType = "section_header") {
                        Text(
                            text = stringResource(R.string.models_section_local),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(top = 6.dp, bottom = 2.dp)
                                .semantics { heading() },
                        )
                    }
                    items(
                        items = filteredInstalledLocal,
                        key = { it.id },
                        contentType = { "model_row" },
                    ) { model ->
                        val isInsufficient = model.ramCompatibility == RamCompatibility.INSUFFICIENT
                        val isTight = model.ramCompatibility == RamCompatibility.TIGHT
                        ModelOptionCard(
                            model = model,
                            selected = model.id == activeModelId,
                            disabled = isInsufficient,
                            insufficientRam = isInsufficient,
                            onClick = {
                                if (isTight && model.id != activeModelId) {
                                    pendingTightRamModel = model
                                } else {
                                    onSelectModel(model.id)
                                }
                            },
                        )
                    }
                }

                item(key = "header_cloud", contentType = "section_header") {
                    Text(
                        text = stringResource(R.string.models_section_cloud, filteredCloudByok.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(top = 8.dp, bottom = 2.dp)
                            .semantics { heading() },
                    )
                }

                items(
                    items = filteredCloudByok,
                    key = { it.id },
                    contentType = { "model_row" },
                ) { model ->
                    ModelOptionCard(
                        model = model,
                        selected = model.id == activeModelId,
                        disabled = offlineMode && !model.isReachableOffline,
                        insufficientRam = false,
                        onClick = { onSelectModel(model.id) },
                    )
                }

                if (filteredInstalledLocal.isEmpty() && filteredCloudByok.isEmpty()) {
                    item(key = "empty_models", contentType = "empty_state") {
                        Text(
                            text = if (searchQuery.isBlank()) {
                                stringResource(R.string.models_no_results)
                            } else {
                                stringResource(R.string.models_no_match_query, searchQuery)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    }
                }
            }
        }
    }

    val tightModel = pendingTightRamModel
    if (tightModel != null) {
        TightRamWarningDialog(
            model = tightModel,
            isDownload = false,
            availableRamGb = availableRamGb,
            totalRamGb = totalRamGb,
            onConfirm = {
                pendingTightRamModel = null
                onSelectModel(tightModel.id)
            },
            onDismiss = { pendingTightRamModel = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelOptionCard(
    model: ModelOptionUi,
    selected: Boolean,
    disabled: Boolean,
    insufficientRam: Boolean,
    onClick: () -> Unit,
) {
    val extended = AgentMeshTheme.extendedColors
    Surface(
        onClick = onClick,
        enabled = !disabled,
        shape = AgentMeshRadius.ListRowShape,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = AgentMeshRadius.HairlineWidth,
            color = if (selected) extended.glacierAccent else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (disabled) 0.48f else 1f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = model.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (model.supportsImageGeneration) {
                        Surface(
                            shape = AgentMeshRadius.BadgeShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Image,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(11.dp),
                                )
                                Text(
                                    text = stringResource(R.string.image_badge_label),
                                    style = AgentMeshMonoStyles.badge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }
                    if (model.quantization != null) {
                        Surface(
                            shape = AgentMeshRadius.BadgeShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        ) {
                            Text(
                                text = model.quantization,
                                style = AgentMeshMonoStyles.badge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (model.runtime == ModelRuntime.LOCAL && model.ramCompatibility != null) {
                        RamCompatibilityBadge(compatibility = model.ramCompatibility)
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val metaColor = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    if (model.runtime == ModelRuntime.LOCAL) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (insufficientRam) MaterialTheme.colorScheme.error else extended.success,
                                ),
                        )
                        Text(
                            text = if (insufficientRam) {
                                stringResource(R.string.local_models_insufficient_ram_hint)
                            } else {
                                stringResource(
                                    R.string.models_meta_offline_ready,
                                    model.ramLabel.orEmpty(),
                                    model.speedOrLatency,
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (insufficientRam) MaterialTheme.colorScheme.error else metaColor,
                        )
                    } else {
                        Text(
                            text = "${model.provider} · ${if (disabled) stringResource(R.string.models_unavailable_offline) else model.speedOrLatency}",
                            style = MaterialTheme.typography.bodySmall,
                            color = metaColor,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLowest,
                    ),
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.models_cd_selected),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                } else {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.size(22.dp),
                    ) {}
                }
            }
        }
    }
}
