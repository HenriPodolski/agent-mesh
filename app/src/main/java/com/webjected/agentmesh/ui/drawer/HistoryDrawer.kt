package com.webjected.agentmesh.ui.drawer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PermanentDrawerSheet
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.BuildConfig
import com.webjected.agentmesh.R
import com.webjected.agentmesh.ui.components.AgentMeshLogo
import com.webjected.agentmesh.ui.model.AppDestination
import com.webjected.agentmesh.ui.model.ChatThreadUi
import com.webjected.agentmesh.ui.model.ThreadGroup
import com.webjected.agentmesh.ui.theme.AgentMeshMonoStyles
import com.webjected.agentmesh.ui.theme.AgentMeshRadius
import com.webjected.agentmesh.ui.theme.AgentMeshTheme

@Composable
fun HistoryDrawerSheet(
    threads: List<ChatThreadUi>,
    activeThreadId: String,
    currentDestination: AppDestination,
    activeTaskCount: Int,
    enabledMcpCount: Int,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onNewChat: () -> Unit,
    onNavigateToTasks: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToAbout: () -> Unit = {},
    onSelectThread: (String) -> Unit,
    onTogglePinThread: (String) -> Unit,
    onRenameThread: (String, String) -> Unit = { _, _ -> },
    onDeleteThread: (String) -> Unit,
    onCloseDrawer: () -> Unit,
    isPermanent: Boolean = false,
    isLoading: Boolean = false,
    drawerState: DrawerState = rememberDrawerState(DrawerValue.Closed),
) {
    var renamingThread by remember { mutableStateOf<ChatThreadUi?>(null) }
    var deletingThread by remember { mutableStateOf<ChatThreadUi?>(null) }
    val haptics = LocalHapticFeedback.current

    val pinnedThreads = remember(threads) { threads.filter { it.isPinned } }
    val groupedThreads = remember(threads) {
        val unpinned = threads.filterNot { it.isPinned }
        listOf(ThreadGroup.TODAY, ThreadGroup.YESTERDAY, ThreadGroup.PREVIOUS_7_DAYS)
            .mapNotNull { group ->
                val items = unpinned.filter { it.group == group }
                if (items.isEmpty()) null else group to items
            }
    }

    val drawerBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AgentMeshLogo(size = 26.dp)
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.drawer_tagline),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (!isPermanent) {
                    IconButton(onClick = onCloseDrawer) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close_drawer),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            HorizontalDivider(
                thickness = AgentMeshRadius.HairlineWidth,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                Surface(
                    onClick = onNewChat,
                    shape = AgentMeshRadius.PillShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.nav_new_chat),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }

                DrawerNavRow(
                    icon = Icons.Rounded.Schedule,
                    label = stringResource(R.string.nav_planned_tasks),
                    selected = currentDestination == AppDestination.PLANNED_TASKS,
                    trailingBadge = pluralStringResource(R.plurals.drawer_active_tasks, activeTaskCount, activeTaskCount),
                    onClick = onNavigateToTasks,
                )

                DrawerNavRow(
                    icon = Icons.Rounded.Settings,
                    label = stringResource(R.string.nav_settings),
                    selected = currentDestination == AppDestination.SETTINGS,
                    onClick = onNavigateToSettings,
                )

                DrawerNavRow(
                    icon = Icons.Rounded.Info,
                    label = stringResource(R.string.nav_about),
                    selected = currentDestination == AppDestination.ABOUT,
                    onClick = onNavigateToAbout,
                )
            }

            Surface(
                shape = AgentMeshRadius.CodeBlockShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    AgentMeshRadius.HairlineWidth,
                    MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = stringResource(R.string.drawer_search_placeholder),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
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
                            onClick = { onSearchQueryChange("") },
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

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (pinnedThreads.isNotEmpty()) {
                    item(key = "header_pinned", contentType = "section_header") {
                        DrawerSectionHeader(stringResource(R.string.drawer_pinned))
                    }
                    items(
                        items = pinnedThreads,
                        key = { "pinned_${it.id}" },
                        contentType = { "thread_row" },
                    ) { thread ->
                        DrawerThreadRow(
                            thread = thread,
                            isSelected = thread.id == activeThreadId && currentDestination == AppDestination.ACTIVE_CHAT,
                            onClick = { onSelectThread(thread.id) },
                            onTogglePin = { onTogglePinThread(thread.id) },
                            onRename = { renamingThread = thread },
                            onDelete = { deletingThread = thread },
                        )
                    }
                }

                groupedThreads.forEach { (group, items) ->
                    item(key = "header_${group.name}", contentType = "section_header") {
                        val headerText = when (group) {
                            ThreadGroup.PINNED -> stringResource(R.string.drawer_pinned)
                            ThreadGroup.TODAY -> stringResource(R.string.drawer_today)
                            ThreadGroup.YESTERDAY -> stringResource(R.string.drawer_yesterday)
                            ThreadGroup.PREVIOUS_7_DAYS -> stringResource(R.string.drawer_previous_7_days)
                        }
                        DrawerSectionHeader(headerText)
                    }
                    items(
                        items = items,
                        key = { it.id },
                        contentType = { "thread_row" },
                    ) { thread ->
                        DrawerThreadRow(
                            thread = thread,
                            isSelected = thread.id == activeThreadId && currentDestination == AppDestination.ACTIVE_CHAT,
                            onClick = { onSelectThread(thread.id) },
                            onTogglePin = { onTogglePinThread(thread.id) },
                            onRename = { renamingThread = thread },
                            onDelete = { deletingThread = thread },
                        )
                    }
                }

                if (threads.isEmpty() && !isLoading) {
                    item(key = "empty_threads", contentType = "empty_state") {
                        Text(
                            text = stringResource(
                                if (searchQuery.isBlank()) R.string.drawer_no_chats else R.string.drawer_no_matching_threads,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp),
                        )
                    }
                }
            }

            HorizontalDivider(
                thickness = AgentMeshRadius.HairlineWidth,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(AgentMeshTheme.extendedColors.success),
                    )
                    Text(
                        text = pluralStringResource(R.plurals.drawer_mcp_servers_ready, enabledMcpCount, enabledMcpCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    style = AgentMeshMonoStyles.badge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (isPermanent) {
        PermanentDrawerSheet(
            drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier
                .width(com.webjected.agentmesh.ui.theme.AdaptiveLayout.PermanentDrawerWidth)
                .fillMaxHeight(),
        ) {
            drawerBody()
        }
    } else {
        ModalDrawerSheet(
            // Only the overload with a state closes the drawer on Back.
            drawerState = drawerState,
            drawerShape = AgentMeshRadius.DrawerShape,
            drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth(0.85f)
                .fillMaxHeight(),
        ) {
            drawerBody()
        }
    }

    val targetRename = renamingThread
    if (targetRename != null) {
        var titleDraft by remember(targetRename.id) { mutableStateOf(targetRename.title) }
        AlertDialog(
            onDismissRequest = { renamingThread = null },
            title = { Text(stringResource(R.string.drawer_rename_thread)) },
            text = {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameThread(targetRename.id, titleDraft)
                        renamingThread = null
                    },
                    enabled = titleDraft.isNotBlank(),
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingThread = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    val targetDelete = deletingThread
    if (targetDelete != null) {
        AlertDialog(
            onDismissRequest = { deletingThread = null },
            title = { Text(stringResource(R.string.drawer_delete_dialog_title)) },
            text = { Text(stringResource(R.string.drawer_delete_dialog_body, targetDelete.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onDeleteThread(targetDelete.id)
                        deletingThread = null
                    },
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingThread = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun DrawerNavRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    trailingBadge: String? = null,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = AgentMeshRadius.PillShape,
        color = if (selected) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (trailingBadge != null) {
                Surface(
                    shape = AgentMeshRadius.PillShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = trailingBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .padding(start = 10.dp, top = 12.dp, bottom = 6.dp)
            .semantics { heading() },
    )
}

@Composable
private fun DrawerThreadRow(
    thread: ChatThreadUi,
    isSelected: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        shape = AgentMeshRadius.CodeBlockShape,
        color = if (isSelected) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = thread.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (thread.isScheduled) {
                        Surface(
                            shape = AgentMeshRadius.BadgeShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = stringResource(R.string.drawer_scheduled_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = thread.timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!thread.attachedFolderName.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = thread.attachedFolderName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_thread_actions),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(if (thread.isPinned) R.string.drawer_unpin else R.string.drawer_pin)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            menuExpanded = false
                            onTogglePin()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.drawer_rename)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}
