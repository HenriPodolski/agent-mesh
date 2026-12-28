package com.webjected.agentmesh.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.images.GeneratedImagesStorageSummary
import com.webjected.agentmesh.data.images.ImageGenerationPolicy
import com.webjected.agentmesh.ui.model.BackupPromptMode

@Composable
fun BackupImagesChoiceDialog(
    mode: BackupPromptMode,
    summary: GeneratedImagesStorageSummary,
    initialIncludeImages: Boolean,
    onConfirm: (includeImages: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var includeImages by remember(mode, initialIncludeImages) { mutableStateOf(initialIncludeImages) }
    val sizeLabel = remember(summary.totalBytes) {
        ImageGenerationPolicy.formatByteSize(summary.totalBytes)
    }

    val titleRes = if (mode == BackupPromptMode.MANUAL_EXPORT) {
        R.string.backup_images_dialog_export_title
    } else {
        R.string.backup_images_dialog_snapshot_title
    }
    val confirmRes = if (mode == BackupPromptMode.MANUAL_EXPORT) {
        R.string.backup_images_dialog_confirm_export
    } else {
        R.string.backup_images_dialog_confirm_backup
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(titleRes)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = pluralStringResource(
                        R.plurals.backup_images_dialog_body,
                        summary.imageCount,
                        summary.imageCount,
                        sizeLabel,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = includeImages,
                            onValueChange = { includeImages = it },
                            role = Role.Checkbox,
                        ),
                ) {
                    Checkbox(
                        checked = includeImages,
                        onCheckedChange = null,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                    Text(
                        text = stringResource(R.string.backup_images_dialog_toggle, sizeLabel),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        if (includeImages) {
                            R.string.backup_images_dialog_zip_hint
                        } else {
                            R.string.backup_images_dialog_json_hint
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(includeImages) }) {
                Text(text = stringResource(confirmRes))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}
