package com.webjected.agentmesh.ui.workspace

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.workspace.AttachedFolderConfig
import com.webjected.agentmesh.data.workspace.WorkspaceInspectionSummary
import com.webjected.agentmesh.ui.theme.AgentMeshMonoStyles
import com.webjected.agentmesh.ui.theme.AgentMeshRadius

/**
 * Compact pill rendered inside [com.webjected.agentmesh.ui.components.ChatComposer] showing
 * the currently attached device folder, its access mode, `AGENTS.md` status, and quick detach.
 */
@Composable
fun AttachedFolderPill(
    folder: AttachedFolderConfig,
    inspection: WorkspaceInspectionSummary?,
    onClick: () -> Unit,
    onDetach: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accessLost = inspection != null && !inspection.hasAccess
    val hasAgentsMd = folder.shouldLoadAgentsMd && inspection?.hasAgentsMd == true

    val containerColor = when {
        accessLost -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
        folder.canWrite -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderColor = when {
        accessLost -> MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
        folder.canWrite -> MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val iconTint = when {
        accessLost -> MaterialTheme.colorScheme.error
        folder.canWrite -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = onClick,
        shape = AgentMeshRadius.CodeBlockShape,
        color = containerColor,
        border = BorderStroke(AgentMeshRadius.HairlineWidth, borderColor),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
        ) {
            Icon(
                imageVector = when {
                    accessLost -> Icons.Rounded.FolderOff
                    !folder.canWrite -> Icons.Rounded.Lock
                    else -> Icons.Rounded.Folder
                },
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = folder.displayName,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(6.dp))

            if (hasAgentsMd && !accessLost) {
                Surface(
                    shape = AgentMeshRadius.BadgeShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = stringResource(R.string.folder_badge_agents_md),
                        style = AgentMeshMonoStyles.badge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
            }

            Surface(
                shape = AgentMeshRadius.BadgeShape,
                color = when {
                    accessLost -> MaterialTheme.colorScheme.error
                    folder.canWrite -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                },
            ) {
                Text(
                    text = stringResource(
                        when {
                            accessLost -> R.string.folder_badge_reconnect
                            folder.canWrite -> R.string.folder_badge_rw
                            else -> R.string.folder_badge_ro
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        accessLost -> MaterialTheme.colorScheme.onError
                        folder.canWrite -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }

            androidx.compose.material3.IconButton(
                onClick = onDetach,
                modifier = Modifier.size(48.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(22.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.folder_cd_detach),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Proactive banner rendered above the chat composer when a folder is attached but the active
 * model does not support live tool calling, offering one-tap model switching.
 */
@Composable
fun FolderModelUnsupportedBanner(
    modelShortName: String,
    onSwitchModelClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = AgentMeshRadius.ListRowShape,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f),
        border = BorderStroke(
            AgentMeshRadius.HairlineWidth,
            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f),
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.folder_model_unsupported_banner, modelShortName),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Surface(
                onClick = onSwitchModelClick,
                shape = AgentMeshRadius.PillShape,
                color = MaterialTheme.colorScheme.primary,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.folder_switch_model_action),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
