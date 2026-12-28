package com.webjected.agentmesh.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.local.llm.LocalBackendStatus
import com.webjected.agentmesh.data.local.llm.LocalRuntimeStatus
import com.webjected.agentmesh.data.local.llm.RamCompatibility
import com.webjected.agentmesh.ui.components.AgentMeshOutlinedTextField
import com.webjected.agentmesh.ui.components.RamCompatibilityBadge
import com.webjected.agentmesh.ui.components.TightRamWarningDialog
import com.webjected.agentmesh.ui.model.HfAuthFeedback
import com.webjected.agentmesh.ui.model.ModelOptionUi
import com.webjected.agentmesh.ui.theme.AgentMeshMonoStyles
import com.webjected.agentmesh.ui.theme.AgentMeshRadius
import com.webjected.agentmesh.ui.theme.AgentMeshTheme
import kotlin.math.roundToInt

private sealed interface PendingTightRamAction {
    val model: ModelOptionUi

    data class Download(override val model: ModelOptionUi) : PendingTightRamAction
    data class Load(override val model: ModelOptionUi) : PendingTightRamAction
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun LocalModelsSheet(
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
    var pendingDeleteModel by remember { mutableStateOf<ModelOptionUi?>(null) }
    var pendingTightRamAction by remember { mutableStateOf<PendingTightRamAction?>(null) }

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
                .imePadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_local_models_title),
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
                            text = stringResource(R.string.local_models_device_memory),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(
                                R.string.local_models_ram_available,
                                "%.1f".format(availableRamGb),
                                "%.1f".format(totalRamGb),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val usedFraction = if (totalRamGb > 0f) {
                        ((totalRamGb - availableRamGb) / totalRamGb).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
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
                                ?: stringResource(R.string.local_models_cpu_fallback_default),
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
                        text = stringResource(R.string.local_models_gpu_active),
                        style = MaterialTheme.typography.labelSmall,
                        color = AgentMeshTheme.extendedColors.success,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            if (installed.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.local_models_section_installed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                installed.forEach { model ->
                    val isInsufficient = model.ramCompatibility == RamCompatibility.INSUFFICIENT
                    val isTight = model.ramCompatibility == RamCompatibility.TIGHT
                    val isActive = activeModelId == model.id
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
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(14.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = model.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        model.ramCompatibility?.let { compat ->
                                            RamCompatibilityBadge(compatibility = compat)
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = listOfNotNull(model.quantization, model.ramLabel, model.sizeLabel)
                                            .joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Surface(
                                        onClick = {
                                            if (isActive) {
                                                onSelectModel(model.id)
                                            } else if (isTight) {
                                                pendingTightRamAction = PendingTightRamAction.Load(model)
                                            } else if (!isInsufficient) {
                                                onSelectModel(model.id)
                                            }
                                        },
                                        enabled = !isInsufficient,
                                        shape = AgentMeshRadius.PillShape,
                                        color = if (isInsufficient) {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer
                                        },
                                        modifier = Modifier.alpha(if (isInsufficient) 0.55f else 1f),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (isActive) R.string.local_models_loaded else R.string.local_models_load,
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isInsufficient) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            },
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = { pendingDeleteModel = model },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = stringResource(
                                                R.string.local_models_cd_delete,
                                                model.name,
                                            ),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                            if (isInsufficient) {
                                Text(
                                    text = stringResource(R.string.local_models_insufficient_ram_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }

            if (downloadable.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.local_models_section_available),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                downloadable.forEach { model ->
                    val isPreselected = model.id == selectedDownloadId
                    val isInsufficient = model.ramCompatibility == RamCompatibility.INSUFFICIENT
                    val isTight = model.ramCompatibility == RamCompatibility.TIGHT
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
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = model.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        model.ramCompatibility?.let { compat ->
                                            RamCompatibilityBadge(compatibility = compat)
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = listOfNotNull(model.quantization, model.sizeLabel, model.ramLabel)
                                            .joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                val needsToken = model.requiresAuth && huggingFaceToken.isBlank()
                                if (model.isDownloading) {
                                    OutlinedButton(
                                        onClick = { onCancelDownload(model.id) },
                                        shape = AgentMeshRadius.PillShape,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                R.string.local_models_cancel_progress,
                                                (model.downloadProgress * 100).roundToInt(),
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            selectedDownloadId = model.id
                                            if (isTight) {
                                                pendingTightRamAction = PendingTightRamAction.Download(model)
                                            } else if (!isInsufficient) {
                                                onStartDownload(model.id)
                                            }
                                        },
                                        enabled = !needsToken && !isInsufficient,
                                        shape = AgentMeshRadius.PillShape,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.local_models_download),
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }

                            if (isInsufficient) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.local_models_insufficient_ram_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            } else if (model.isDownloading) {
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
                    val source = selectedDownload.authSourceLabel
                        ?: stringResource(R.string.local_models_provider_fallback)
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
                                    text = stringResource(R.string.local_models_auth_required, source),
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
                                label = stringResource(R.string.local_models_access_token_label, source),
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
                Text(stringResource(R.string.local_models_import_file))
            }
        }
    }

    val modelToDelete = pendingDeleteModel
    if (modelToDelete != null) {
        val sizeSuffix = modelToDelete.sizeLabel?.let { " ($it)" }.orEmpty()
        AlertDialog(
            onDismissRequest = { pendingDeleteModel = null },
            title = {
                Text(
                    text = stringResource(R.string.local_models_delete_dialog_title),
                    style = MaterialTheme.typography.titleMedium,
                )
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.local_models_delete_dialog_body,
                        "${modelToDelete.name}$sizeSuffix",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteModel = null
                        onDeleteInstalledModel(modelToDelete.id)
                    },
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteModel = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    val tightAction = pendingTightRamAction
    if (tightAction != null) {
        TightRamWarningDialog(
            model = tightAction.model,
            isDownload = tightAction is PendingTightRamAction.Download,
            availableRamGb = availableRamGb,
            totalRamGb = totalRamGb,
            onConfirm = {
                pendingTightRamAction = null
                when (tightAction) {
                    is PendingTightRamAction.Download -> onStartDownload(tightAction.model.id)
                    is PendingTightRamAction.Load -> onSelectModel(tightAction.model.id)
                }
            },
            onDismiss = { pendingTightRamAction = null },
        )
    }
}
