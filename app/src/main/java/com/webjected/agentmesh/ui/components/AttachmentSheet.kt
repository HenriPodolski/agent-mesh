package com.webjected.agentmesh.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.R
import com.webjected.agentmesh.ui.theme.AgentMeshRadius

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentSheet(
    attachedFolderName: String? = null,
    onPickPhotos: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickDocument: () -> Unit,
    onPickFolder: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = AgentMeshRadius.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.attach_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.attach_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(4.dp))

            AttachmentSourceRow(
                icon = Icons.Rounded.PhotoLibrary,
                title = stringResource(R.string.attach_photos_title),
                subtitle = stringResource(R.string.attach_photos_subtitle),
                onClick = {
                    onDismiss()
                    onPickPhotos()
                },
            )
            AttachmentSourceRow(
                icon = Icons.Rounded.CameraAlt,
                title = stringResource(R.string.attach_camera_title),
                subtitle = stringResource(R.string.attach_camera_subtitle),
                onClick = {
                    onDismiss()
                    onTakePhoto()
                },
            )
            AttachmentSourceRow(
                icon = Icons.Rounded.Description,
                title = stringResource(R.string.attach_doc_title),
                subtitle = stringResource(R.string.attach_doc_subtitle),
                onClick = {
                    onDismiss()
                    onPickDocument()
                },
            )
            AttachmentSourceRow(
                icon = Icons.Rounded.CreateNewFolder,
                title = if (attachedFolderName.isNullOrBlank()) {
                    stringResource(R.string.attach_folder_title)
                } else {
                    stringResource(R.string.attach_folder_replace_title)
                },
                subtitle = if (attachedFolderName.isNullOrBlank()) {
                    stringResource(R.string.attach_folder_subtitle)
                } else {
                    stringResource(R.string.attach_folder_replace_subtitle, attachedFolderName)
                },
                onClick = {
                    onDismiss()
                    onPickFolder()
                },
            )
        }
    }
}

@Composable
private fun AttachmentSourceRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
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
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
        ) {
            Surface(
                shape = AgentMeshRadius.BadgeShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
