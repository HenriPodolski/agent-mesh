package com.webjected.agentmesh.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.attachments.ContextBudgetStatus
import com.webjected.agentmesh.data.images.ImageGenerationOptions
import com.webjected.agentmesh.data.workspace.AttachedFolderConfig
import com.webjected.agentmesh.data.workspace.WorkspaceInspectionSummary
import com.webjected.agentmesh.ui.model.AttachmentChipUi
import com.webjected.agentmesh.ui.theme.AgentMeshRadius
import com.webjected.agentmesh.ui.workspace.AttachedFolderPill

object ChatComposerDefaults {
    /**
     * Multiline composer keyboard configuration: keeps the Enter/Newline key on the soft
     * keyboard (`ImeAction.Default`) so users can insert newlines freely and submit using the
     * dedicated send button in the chat window.
     */
    val inputKeyboardOptions: KeyboardOptions = KeyboardOptions(
        capitalization = KeyboardCapitalization.Sentences,
        imeAction = ImeAction.Default,
    )
}

@Composable
fun ChatComposer(
    text: String,
    isStreaming: Boolean,
    activeMcpCount: Int,
    mcpEnabled: Boolean,
    attachments: List<AttachmentChipUi>,
    modifier: Modifier = Modifier,
    attachedFolder: AttachedFolderConfig? = null,
    attachedFolderInspection: WorkspaceInspectionSummary? = null,
    contextBudget: ContextBudgetStatus? = null,
    supportsImageGeneration: Boolean = false,
    canToggleImageOutput: Boolean = false,
    imageGenerationOptions: ImageGenerationOptions = ImageGenerationOptions(),
    onImageOptionsClick: () -> Unit = {},
    onTextChange: (String) -> Unit,
    onSendOrStop: () -> Unit,
    onAttachClick: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onFolderPillClick: () -> Unit = {},
    onDetachFolder: () -> Unit = {},
    onMcpPillClick: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            if (contextBudget != null && contextBudget.isWarning) {
                ContextBudgetWarningPill(budget = contextBudget)
            }

            Surface(
                shape = AgentMeshRadius.ComposerShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(
                    width = AgentMeshRadius.HairlineWidth,
                    color = MaterialTheme.colorScheme.outlineVariant,
                ),
                shadowElevation = 3.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (attachedFolder != null) {
                        AttachedFolderPill(
                            folder = attachedFolder,
                            inspection = attachedFolderInspection,
                            onClick = onFolderPillClick,
                            onDetach = onDetachFolder,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }

                    if (attachments.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(bottom = 8.dp),
                        ) {
                            attachments.forEach { attachment ->
                                AttachmentPreviewItem(
                                    attachment = attachment,
                                    onRemove = { onRemoveAttachment(attachment.id) },
                                )
                            }
                        }
                    }

                    BasicTextField(
                        value = text,
                        onValueChange = onTextChange,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        singleLine = false,
                        maxLines = 5,
                        keyboardOptions = ChatComposerDefaults.inputKeyboardOptions,
                        decorationBox = { innerTextField ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 28.dp)
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            ) {
                                if (text.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.composer_placeholder),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                innerTextField()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    val haptics = LocalHapticFeedback.current
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            IconButton(
                                onClick = onAttachClick,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(
                                        AgentMeshRadius.HairlineWidth,
                                        MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = stringResource(R.string.cd_attach),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }

                            Surface(
                                onClick = onMcpPillClick,
                                shape = AgentMeshRadius.PillShape,
                                color = if (mcpEnabled) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    AgentMeshRadius.HairlineWidth,
                                    if (mcpEnabled) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                ),
                                modifier = Modifier.heightIn(min = 36.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Build,
                                        contentDescription = null,
                                        tint = if (mcpEnabled) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = if (mcpEnabled) {
                                            stringResource(R.string.composer_mcp_count, activeMcpCount)
                                        } else {
                                            stringResource(R.string.composer_mcp_off)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (mcpEnabled) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }

                            if (supportsImageGeneration) {
                                ComposerImageOptionsPill(
                                    options = imageGenerationOptions,
                                    canToggleImageOutput = canToggleImageOutput,
                                    onClick = onImageOptionsClick,
                                )
                            }
                        }

                        val canSend = isStreaming || text.isNotBlank() || attachments.isNotEmpty()
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSendOrStop()
                            },
                            enabled = canSend,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (canSend) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                modifier = Modifier.size(38.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isStreaming) {
                                            Icons.Rounded.Stop
                                        } else {
                                            Icons.Rounded.ArrowUpward
                                        },
                                        contentDescription = stringResource(
                                            if (isStreaming) R.string.cd_stop_generation else R.string.cd_send,
                                        ),
                                        tint = if (canSend) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContextBudgetWarningPill(
    budget: ContextBudgetStatus,
) {
    val containerColor = if (budget.isCritical) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (budget.isCritical) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = AgentMeshRadius.PillShape,
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = stringResource(
                    R.string.context_budget_warning,
                    budget.usagePercent,
                    budget.estimatedTokens / 1000,
                    budget.maxContextTokens / 1000,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AttachmentPreviewItem(
    attachment: AttachmentChipUi,
    onRemove: () -> Unit,
) {
    val previewModel: Any? = remember(attachment.id, attachment.previewUri, attachment.previewBase64) {
        when {
            !attachment.previewUri.isNullOrBlank() -> attachment.previewUri
            !attachment.previewBase64.isNullOrBlank() -> runCatching {
                android.util.Base64.decode(attachment.previewBase64, android.util.Base64.DEFAULT)
            }.getOrNull()
            else -> null
        }
    }
    if (previewModel != null) {
        Box(modifier = Modifier.size(56.dp)) {
            Surface(
                shape = AgentMeshRadius.CodeBlockShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxSize(),
            ) {
                AsyncImage(
                    model = previewModel,
                    contentDescription = attachment.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(AgentMeshRadius.CodeBlockShape),
                )
            }
            Surface(
                onClick = onRemove,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(18.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_remove_named, attachment.name),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
        }
        return
    }

    Surface(
        shape = AgentMeshRadius.CodeBlockShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.heightIn(min = 56.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 2.dp)
                .widthIn(max = 210.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = attachment.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = attachment.mimeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(48.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(20.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_remove_named, attachment.name),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }
        }
    }
}
