package com.webjected.agentmesh.ui.workspace

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.workspace.WorkspaceInspectionSummary
import com.webjected.agentmesh.ui.theme.AgentMeshMonoStyles
import com.webjected.agentmesh.ui.theme.AgentMeshRadius

/**
 * IDE-style Workspace Trust prompt shown upfront whenever the user picks a device folder.
 * Lets the user inspect `AGENTS.md` (if detected) before deciding between Trusted Read & Write
 * or Restricted Read-Only mode.
 */
@Composable
fun FolderTrustDialog(
    summary: WorkspaceInspectionSummary,
    activeModelShortName: String?,
    activeModelSupportsTools: Boolean,
    onTrustFolder: () -> Unit,
    onOpenReadOnly: () -> Unit,
    onCancel: () -> Unit,
) {
    var previewExpanded by remember(summary.treeUri) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onCancel,
        shape = AgentMeshRadius.TaskCardShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        icon = {
            Surface(
                shape = AgentMeshRadius.BadgeShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(44.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        },
        title = {
            Text(
                text = stringResource(R.string.folder_trust_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                // Selected folder identity card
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
                        modifier = Modifier.padding(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = summary.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val metaLine = buildString {
                                if (summary.pathHint.isNotBlank()) append(summary.pathHint)
                                if (summary.topLevelCount > 0) {
                                    if (isNotEmpty()) append(" · ")
                                    append(
                                        pluralStringResource(
                                            R.plurals.folder_top_level_items,
                                            summary.topLevelCount,
                                            summary.topLevelCount,
                                        ),
                                    )
                                }
                            }
                            if (metaLine.isNotBlank()) {
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.folder_trust_body, summary.displayName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Text(
                    text = stringResource(R.string.folder_trust_readonly_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (summary.hasAgentsMd) {
                    Surface(
                        shape = AgentMeshRadius.CodeBlockShape,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                        border = BorderStroke(
                            AgentMeshRadius.HairlineWidth,
                            MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.folder_trust_agents_detected),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                                if (!summary.agentsMdPreview.isNullOrBlank()) {
                                    TextButton(onClick = { previewExpanded = !previewExpanded }) {
                                        Text(
                                            text = stringResource(
                                                if (previewExpanded) {
                                                    R.string.folder_trust_agents_preview_hide
                                                } else {
                                                    R.string.folder_trust_agents_preview_show
                                                },
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                }
                            }
                            AnimatedVisibility(visible = previewExpanded && !summary.agentsMdPreview.isNullOrBlank()) {
                                Surface(
                                    shape = AgentMeshRadius.BadgeShape,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 140.dp),
                                ) {
                                    Text(
                                        text = summary.agentsMdPreview.orEmpty(),
                                        style = AgentMeshMonoStyles.jsonPayload,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .verticalScroll(rememberScrollState())
                                            .padding(8.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                if (!activeModelSupportsTools && !activeModelShortName.isNullOrBlank()) {
                    Surface(
                        shape = AgentMeshRadius.CodeBlockShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.folder_trust_model_note, activeModelShortName),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Button(
                        onClick = onTrustFolder,
                        shape = AgentMeshRadius.PillShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.folder_trust_confirm))
                    }
                    FilledTonalButton(
                        onClick = onOpenReadOnly,
                        shape = AgentMeshRadius.PillShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.folder_trust_readonly))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}
