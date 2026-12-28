package com.webjected.agentmesh.ui.tasks

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.mcp.LocalMcpToolProvider
import com.webjected.agentmesh.data.text.AppText
import com.webjected.agentmesh.data.worker.TaskFrequency
import com.webjected.agentmesh.data.worker.TaskScheduleSpec
import com.webjected.agentmesh.ui.components.AgentMeshOutlinedTextField
import com.webjected.agentmesh.ui.components.ModelSelectorSheet
import com.webjected.agentmesh.ui.components.markdown.MarkdownRenderer
import com.webjected.agentmesh.ui.model.ChatThreadUi
import com.webjected.agentmesh.ui.model.McpPermissionMode
import com.webjected.agentmesh.ui.model.McpServerUi
import com.webjected.agentmesh.ui.model.ModelOptionUi
import com.webjected.agentmesh.ui.model.ModelRuntime
import com.webjected.agentmesh.ui.model.ScheduledTaskUi
import com.webjected.agentmesh.ui.theme.AgentMeshMonoStyles
import com.webjected.agentmesh.ui.theme.AgentMeshRadius
import com.webjected.agentmesh.ui.theme.AgentMeshTheme

@Composable
fun PlannedTasksScreen(
    tasks: List<ScheduledTaskUi>,
    activeTaskCount: Int,
    modifier: Modifier = Modifier,
    availableModels: List<ModelOptionUi> = emptyList(),
    activeModelId: String = "",
    availableMcpServers: List<McpServerUi> = emptyList(),
    existingThreads: List<ChatThreadUi> = emptyList(),
    onToggleTask: (String) -> Unit,
    onRunNow: (String) -> Unit,
    onOpenThread: (String) -> Unit = {},
    onSaveTask: (
        taskId: String?,
        title: String,
        prompt: String,
        scheduleSpec: TaskScheduleSpec,
        model: String,
        mcpIds: List<String>,
        requireCharging: Boolean,
        requireWifi: Boolean,
        deliveryMode: String,
        targetConversationId: String?,
    ) -> Unit,
    onDeleteTask: (String) -> Unit = {},
) {
    var selectedLogTaskId by remember { mutableStateOf<String?>(null) }
    var showCreateSheet by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<ScheduledTaskUi?>(null) }

    val mcpNameById = remember(availableMcpServers) {
        availableMcpServers.associate { it.id to it.name }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = pluralStringResource(R.plurals.drawer_active_tasks, activeTaskCount, activeTaskCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (tasks.isEmpty()) {
                item(key = "empty") {
                    Surface(
                        shape = AgentMeshRadius.TaskCardShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(18.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.tasks_empty_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.tasks_empty_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            items(
                items = tasks,
                key = { it.id },
                contentType = { "task_card" },
            ) { task ->
                PlannedTaskCard(
                    task = task,
                    mcpNameById = mcpNameById,
                    onClickCard = { selectedLogTaskId = task.id },
                    onToggle = { onToggleTask(task.id) },
                    onRunNow = { onRunNow(task.id) },
                )
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showCreateSheet = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = AgentMeshRadius.ListRowShape,
            // The button hides its text from screen readers, so the icon carries the label.
            icon = { Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.tasks_new_task)) },
            text = { Text(stringResource(R.string.tasks_new_task), style = MaterialTheme.typography.labelLarge) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 20.dp),
        )
    }

    var pendingDeleteTask by remember { mutableStateOf<ScheduledTaskUi?>(null) }
    val haptics = LocalHapticFeedback.current

    val selectedLogTask = tasks.firstOrNull { it.id == selectedLogTaskId }
    if (selectedLogTask != null) {
        TaskRunLogSheet(
            task = selectedLogTask,
            mcpNameById = mcpNameById,
            onEdit = {
                selectedLogTaskId = null
                editingTask = selectedLogTask
            },
            onDelete = {
                selectedLogTaskId = null
                pendingDeleteTask = selectedLogTask
            },
            onOpenThread = { convId ->
                selectedLogTaskId = null
                onOpenThread(convId)
            },
            onDismiss = { selectedLogTaskId = null },
        )
    }

    val deleteTarget = pendingDeleteTask
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteTask = null },
            title = { Text(stringResource(R.string.tasks_delete_dialog_title)) },
            text = { Text(stringResource(R.string.tasks_delete_dialog_body, deleteTarget.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onDeleteTask(deleteTarget.id)
                        pendingDeleteTask = null
                    },
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTask = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showCreateSheet || editingTask != null) {
        val currentEditing = editingTask
        TaskEditorSheet(
            editingTask = currentEditing,
            availableModels = availableModels,
            activeModelId = activeModelId,
            availableMcpServers = availableMcpServers,
            existingThreads = existingThreads,
            onDismiss = {
                showCreateSheet = false
                editingTask = null
            },
            onSave = { taskId, title, prompt, scheduleSpec, model, mcpIds, charging, wifi, deliveryMode, targetThreadId ->
                onSaveTask(
                    taskId,
                    title,
                    prompt,
                    scheduleSpec,
                    model,
                    mcpIds,
                    charging,
                    wifi,
                    deliveryMode,
                    targetThreadId,
                )
                showCreateSheet = false
                editingTask = null
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlannedTaskCard(
    task: ScheduledTaskUi,
    mcpNameById: Map<String, String>,
    onClickCard: () -> Unit,
    onToggle: () -> Unit,
    onRunNow: () -> Unit,
) {
    Surface(
        onClick = onClickCard,
        shape = AgentMeshRadius.TaskCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${task.scheduleLabel} · ${task.modelLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (task.nextRunLabel.isNotBlank() && task.isEnabled) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = task.nextRunLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = task.isEnabled,
                    onCheckedChange = { onToggle() },
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (task.deliveryMode.equals("EXISTING_THREAD", ignoreCase = true)) {
                    Surface(
                        shape = AgentMeshRadius.BadgeShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.tasks_single_thread_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                task.mcpServerIds.forEach { serverId ->
                    val displayName = mcpNameById[serverId] ?: serverId
                    Surface(
                        shape = AgentMeshRadius.BadgeShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            if (task.isRunning) {
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(AgentMeshRadius.PillShape),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(
                thickness = AgentMeshRadius.HairlineWidth,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val dotColor = if (task.lastStatus.equals("SUCCESS", ignoreCase = true)) {
                        AgentMeshTheme.extendedColors.success
                    } else {
                        MaterialTheme.colorScheme.outline
                    }
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    Text(
                        text = stringResource(R.string.tasks_last_run, task.lastRunLabel),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Surface(
                    onClick = onRunNow,
                    enabled = !task.isRunning,
                    shape = AgentMeshRadius.PillShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    border = BorderStroke(
                        AgentMeshRadius.HairlineWidth,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                    ),
                ) {
                    Text(
                        text = stringResource(if (task.isRunning) R.string.tasks_running else R.string.tasks_run_now),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TaskRunLogSheet(
    task: ScheduledTaskUi,
    mcpNameById: Map<String, String>,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenThread: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val extended = AgentMeshTheme.extendedColors
    val hasFailed = task.lastStatus.equals("FAILED", ignoreCase = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = AgentMeshRadius.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 28.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.tasks_run_log_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Surface(
                    shape = AgentMeshRadius.PillShape,
                    color = if (hasFailed) MaterialTheme.colorScheme.errorContainer else extended.successContainer,
                ) {
                    Text(
                        text = stringResource(taskStatusRes(task.lastStatus)),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasFailed) MaterialTheme.colorScheme.onErrorContainer else extended.success,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = task.title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = task.scheduleLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (task.nextRunLabel.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = task.nextRunLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${task.lastRunLabel} · ${task.runLog.durationLabel} · ${task.runLog.tokenCountLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (task.mcpServerIds.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    task.mcpServerIds.forEach { id ->
                        Surface(
                            shape = AgentMeshRadius.BadgeShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = mcpNameById[id] ?: id,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(
                    onClick = onEdit,
                    shape = AgentMeshRadius.PillShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.tasks_edit))
                }
                OutlinedButton(
                    onClick = onDelete,
                    shape = AgentMeshRadius.PillShape,
                    border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.tasks_delete),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (task.runLog.calls.isNotEmpty()) {
                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = stringResource(R.string.tasks_tool_trace),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    task.runLog.calls.forEach { call ->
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
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text = call.toolUri,
                                    style = AgentMeshMonoStyles.toolUri,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = call.latencyLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.success,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = stringResource(R.string.tasks_summary_output),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = AgentMeshRadius.CodeBlockShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    AgentMeshRadius.HairlineWidth,
                    MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                MarkdownRenderer(
                    markdown = task.runLog.summary,
                    onCopyCode = {},
                    modifier = Modifier.padding(14.dp),
                )
            }

            if (!task.runLog.conversationId.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = { onOpenThread(task.runLog.conversationId) },
                    shape = AgentMeshRadius.PillShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.tasks_open_full_thread), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TaskEditorSheet(
    editingTask: ScheduledTaskUi?,
    availableModels: List<ModelOptionUi>,
    activeModelId: String,
    availableMcpServers: List<McpServerUi>,
    existingThreads: List<ChatThreadUi>,
    onDismiss: () -> Unit,
    onSave: (
        taskId: String?,
        title: String,
        prompt: String,
        scheduleSpec: TaskScheduleSpec,
        model: String,
        mcpIds: List<String>,
        requireCharging: Boolean,
        requireWifi: Boolean,
        deliveryMode: String,
        targetConversationId: String?,
    ) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val initialModelKey = editingTask?.modelId?.takeIf { it.isNotBlank() }
        ?: activeModelId.takeIf { it.isNotBlank() }
        ?: availableModels.firstOrNull { it.isConfigured }?.id
        ?: availableModels.firstOrNull()?.id
        ?: ""
    var showModelSelector by remember { mutableStateOf(false) }

    val mcpOptions: List<McpServerUi> = remember(availableMcpServers) {
        if (availableMcpServers.isNotEmpty()) {
            // Custom MCP servers & built-ins sorted cleanly: custom servers first or enabled first with human-readable names
            availableMcpServers.sortedWith(compareBy<McpServerUi> { it.isBuiltIn }.thenBy { it.name.lowercase() })
        } else {
            listOf(
                McpServerUi(id = LocalMcpToolProvider.SERVER_DEVICE_TIME, name = AppText.get(R.string.mcp_builtin_time), url = "", toolCount = 1, enabled = true, isBuiltIn = true),
                McpServerUi(id = LocalMcpToolProvider.SERVER_SANDBOX_FILES, name = AppText.get(R.string.mcp_builtin_files), url = "", toolCount = 4, enabled = true, isBuiltIn = true),
                McpServerUi(id = LocalMcpToolProvider.SERVER_WEB_FETCH, name = AppText.get(R.string.mcp_builtin_fetch), url = "", toolCount = 2, enabled = true, isBuiltIn = true),
            )
        }
    }

    var title by remember(editingTask?.id) { mutableStateOf(editingTask?.title ?: "") }
    var prompt by remember(editingTask?.id) { mutableStateOf(editingTask?.prompt ?: "") }
    var scheduleSpec by remember(editingTask?.id) {
        mutableStateOf(
            editingTask?.scheduleSpec ?: TaskScheduleSpec(
                frequency = TaskFrequency.DAILY,
                interval = 1,
                hour = 8,
                minute = 0,
            ),
        )
    }
    var selectedModelKey by remember(editingTask?.id) { mutableStateOf(initialModelKey) }
    val selectedMcp = remember(editingTask?.id) {
        mutableStateListOf<String>().apply {
            if (editingTask != null) {
                addAll(editingTask.mcpServerIds)
            } else {
                val defaultIds = availableMcpServers
                    .filter { it.enabled && it.id != LocalMcpToolProvider.SERVER_PLANNED_TASKS }
                    .map { it.id }
                addAll(defaultIds.ifEmpty { listOf(mcpOptions.first().id) })
            }
        }
    }
    var requireCharging by remember(editingTask?.id) {
        mutableStateOf(editingTask?.requireCharging ?: initialModelKey.startsWith("local::"))
    }
    var requireWifi by remember(editingTask?.id) {
        mutableStateOf(editingTask?.requireWifi ?: !initialModelKey.startsWith("local::"))
    }
    var deliveryMode by remember(editingTask?.id) {
        mutableStateOf(editingTask?.deliveryMode ?: "NEW_THREAD")
    }
    var targetConversationId by remember(editingTask?.id) {
        mutableStateOf(editingTask?.targetConversationId)
    }

    val selectedModel = availableModels.firstOrNull { it.id == selectedModelKey }
    val isLocalModel = selectedModel?.runtime == ModelRuntime.LOCAL ||
        selectedModelKey.startsWith("local::")
    val effectiveRequireCharging = requireCharging || isLocalModel

    val defaultTitle = stringResource(R.string.tasks_default_title)
    val defaultPrompt = stringResource(R.string.tasks_default_prompt)
    val canSchedule = scheduleSpec.frequency == TaskFrequency.MANUAL ||
        scheduleSpec.computeNextRun() != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = AgentMeshRadius.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = if (editingTask != null) stringResource(R.string.tasks_edit) else stringResource(R.string.tasks_create_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            AgentMeshOutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = stringResource(R.string.tasks_field_title),
                placeholder = stringResource(R.string.tasks_name_example),
            )

            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = {
                    Text(
                        text = stringResource(R.string.tasks_field_prompt),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                placeholder = {
                    Text(
                        text = stringResource(R.string.tasks_field_prompt_placeholder),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                minLines = 2,
                maxLines = 4,
                shape = AgentMeshRadius.CodeBlockShape,
                modifier = Modifier.fillMaxWidth(),
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.tasks_section_cadence),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() },
                )
                TaskSchedulePicker(
                    spec = scheduleSpec,
                    onSpecChange = { scheduleSpec = it },
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.tasks_section_model),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() },
                )
                val dotColor = if (isLocalModel) {
                    AgentMeshTheme.extendedColors.success
                } else {
                    MaterialTheme.colorScheme.primary
                }
                val displayName = selectedModel?.shortName
                    ?: selectedModelKey.substringAfter("::").ifBlank { stringResource(R.string.tasks_select_model) }
                val providerSubtext = selectedModel?.provider
                    ?: if (selectedModelKey.isBlank()) stringResource(R.string.tasks_select_model_sub) else selectedModelKey.substringBefore("::")
                val runtimeLabel = stringResource(
                    (selectedModel?.runtime ?: if (isLocalModel) ModelRuntime.LOCAL else ModelRuntime.BYOK).labelRes,
                )

                Surface(
                    onClick = { showModelSelector = true },
                    shape = AgentMeshRadius.CodeBlockShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        width = AgentMeshRadius.HairlineWidth,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = providerSubtext,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Surface(
                            shape = AgentMeshRadius.BadgeShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = runtimeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.tasks_section_mcp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() },
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    mcpOptions.forEach { server ->
                        val checked = selectedMcp.contains(server.id)
                        FilterChip(
                            selected = checked,
                            onClick = {
                                if (checked) selectedMcp.remove(server.id) else selectedMcp.add(server.id)
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = when {
                                        checked -> Icons.Rounded.Check
                                        server.isBuiltIn -> Icons.Rounded.Build
                                        else -> Icons.Rounded.Hub
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = {
                                Text(
                                    text = server.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
                val webFetch = mcpOptions.firstOrNull { it.id == LocalMcpToolProvider.SERVER_WEB_FETCH }
                if (
                    webFetch != null && webFetch.id in selectedMcp &&
                    webFetch.permissionMode != McpPermissionMode.ALWAYS_ASK
                ) {
                    Text(
                        text = stringResource(R.string.tasks_web_fetch_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.tasks_section_delivery),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() },
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = deliveryMode == "NEW_THREAD",
                        onClick = {
                            deliveryMode = "NEW_THREAD"
                            targetConversationId = null
                        },
                        label = { Text(stringResource(R.string.tasks_delivery_new_thread)) },
                    )
                    FilterChip(
                        selected = deliveryMode == "EXISTING_THREAD",
                        onClick = { deliveryMode = "EXISTING_THREAD" },
                        label = { Text(stringResource(R.string.tasks_delivery_single_thread)) },
                    )
                }
                if (deliveryMode == "EXISTING_THREAD") {
                    Text(
                        text = stringResource(R.string.tasks_delivery_single_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (existingThreads.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = targetConversationId == null,
                                onClick = { targetConversationId = null },
                                label = { Text(stringResource(R.string.tasks_delivery_auto_create)) },
                            )
                            existingThreads.take(5).forEach { thread ->
                                FilterChip(
                                    selected = targetConversationId == thread.id,
                                    onClick = { targetConversationId = thread.id },
                                    label = {
                                        Text(
                                            text = thread.title.take(24),
                                            maxLines = 1,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.tasks_section_conditions),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() },
                )
                TaskConditionCheckboxRow(
                    checked = effectiveRequireCharging,
                    enabled = !isLocalModel,
                    title = stringResource(R.string.tasks_require_charging),
                    subtitle = stringResource(
                        if (isLocalModel) {
                            R.string.tasks_require_charging_local_hint
                        } else {
                            R.string.tasks_require_charging_hint
                        },
                    ),
                    onCheckedChange = { requireCharging = it },
                )
                TaskConditionCheckboxRow(
                    checked = requireWifi,
                    enabled = true,
                    title = stringResource(R.string.tasks_require_wifi),
                    subtitle = stringResource(R.string.tasks_require_wifi_hint),
                    onCheckedChange = { requireWifi = it },
                )
            }

            Button(
                onClick = {
                    onSave(
                        editingTask?.id,
                        title.trim().ifEmpty { defaultTitle },
                        prompt.trim().ifEmpty { defaultPrompt },
                        scheduleSpec.normalized(),
                        selectedModelKey,
                        selectedMcp.toList(),
                        effectiveRequireCharging,
                        requireWifi,
                        deliveryMode,
                        targetConversationId,
                    )
                },
                enabled = canSchedule,
                shape = AgentMeshRadius.PillShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = if (editingTask != null) stringResource(R.string.tasks_save_changes) else stringResource(R.string.tasks_schedule_button),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }

    if (showModelSelector) {
        ModelSelectorSheet(
            models = availableModels,
            activeModelId = selectedModelKey,
            offlineMode = false,
            onSelectModel = { pickedId ->
                selectedModelKey = pickedId
                if (pickedId.startsWith("local::")) {
                    requireCharging = true
                    requireWifi = false
                }
                showModelSelector = false
            },
            onDismiss = { showModelSelector = false },
            showChatOptions = false,
        )
    }
}

@Composable
private fun TaskConditionCheckboxRow(
    checked: Boolean,
    enabled: Boolean,
    title: String,
    subtitle: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(AgentMeshRadius.CodeBlockShape)
            .heightIn(min = 48.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                onValueChange = onCheckedChange,
                role = Role.Checkbox,
            )
            .padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                },
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@StringRes
private fun taskStatusRes(status: String): Int = when (status.uppercase()) {
    "SUCCESS" -> R.string.status_success
    "FAILED" -> R.string.status_failed
    "RUNNING" -> R.string.tasks_running
    "PAUSED" -> R.string.status_paused
    else -> R.string.status_ready
}
