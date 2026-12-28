package com.webjected.agentmesh.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.R
import com.webjected.agentmesh.ui.theme.AgentMeshRadius

@Composable
fun OfflineBanner(
    visible: Boolean,
    isModelReachableOffline: Boolean,
    onSwitchModelClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier,
    ) {
        val isUnavailable = !isModelReachableOffline
        val containerColor = if (isUnavailable) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer
        }
        val contentColor = if (isUnavailable) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        }
        val dotColor = if (isUnavailable) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.primary
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (isUnavailable) {
                    Arrangement.spacedBy(8.dp, Alignment.Start)
                } else {
                    Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .background(containerColor)
                    .padding(horizontal = 16.dp, vertical = if (isUnavailable) 4.dp else 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = stringResource(
                        if (isUnavailable) R.string.chat_error_offline else R.string.offline_banner,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor,
                    modifier = if (isUnavailable) Modifier.weight(1f) else Modifier,
                )
                if (isUnavailable) {
                    TextButton(
                        onClick = onSwitchModelClick,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.folder_switch_model_action),
                            style = MaterialTheme.typography.labelMedium,
                            color = contentColor,
                        )
                    }
                }
            }
            HorizontalDivider(
                thickness = AgentMeshRadius.HairlineWidth,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}
