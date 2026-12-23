package com.webjected.agentmesh.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.local.llm.RamCompatibility
import com.webjected.agentmesh.ui.model.ModelOptionUi
import com.webjected.agentmesh.ui.theme.AgentMeshRadius

@Composable
internal fun RamCompatibilityBadge(
    compatibility: RamCompatibility,
    modifier: Modifier = Modifier,
) {
    val (labelRes, containerColor, contentColor) = when (compatibility) {
        RamCompatibility.RECOMMENDED -> Triple(
            R.string.local_models_recommended_badge,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        RamCompatibility.TIGHT -> Triple(
            R.string.local_models_tight_ram_badge,
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )
        RamCompatibility.INSUFFICIENT -> Triple(
            R.string.local_models_insufficient_ram_badge,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
    }
    Surface(
        shape = AgentMeshRadius.BadgeShape,
        color = containerColor,
        modifier = modifier,
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
internal fun TightRamWarningDialog(
    model: ModelOptionUi,
    isDownload: Boolean,
    availableRamGb: Float,
    totalRamGb: Float,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val titleRes = if (isDownload) {
        R.string.local_models_tight_ram_download_title
    } else {
        R.string.local_models_tight_ram_load_title
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            val body = if (totalRamGb > 0f) {
                stringResource(
                    R.string.local_models_tight_ram_warning_body,
                    model.name,
                    model.ramLabel.orEmpty(),
                    "%.1f".format(availableRamGb),
                    "%.1f".format(totalRamGb),
                )
            } else {
                stringResource(
                    R.string.local_models_tight_ram_warning_body_short,
                    model.name,
                    model.ramLabel.orEmpty(),
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.local_models_tight_ram_continue))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
