package com.webjected.agentmesh.ui.tasks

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.R
import com.webjected.agentmesh.ui.components.AgentMeshOutlinedTextField
import com.webjected.agentmesh.ui.components.markdown.MarkdownRenderer
import com.webjected.agentmesh.ui.model.ChatThreadUi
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
    availableModels: List<ModelOptionUi> = emptyList(),
    activeModelId: String = "",
    availableMcpServers: List<McpServerUi> = emptyList(),
    existingThreads: List<ChatThreadUi> = emptyList(),
    onToggleTask: (String) -> Unit,
    onRunNow: (String) -> Unit,
    onOpenThread: (String) -> Unit = {},
    onCreateTask: (
        title: String,
        prompt: String,
        schedule: String,
        model: String,
        mcpIds: List<String>,
        requireCharging: Boolean,
        requireWifi: Boolean,
        deliveryMode: String,
        targetConversationId: String?,
    ) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedLogTaskId by remember { mutableStateOf<String?>(null) }
    var showCreateSheet by remember { mutableStateOf(false) }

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
                        text = stringResource(R.string.tasks_header_workmanager, activeTaskCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.tasks_tap_for_log),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            items(tasks, key = { it.id }) { task ->
                PlannedTaskCard(
                    task = task,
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
            icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
            text = { Text(stringResource(R.string.tasks_new_task), style = MaterialTheme.typography.labelLarge) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 20.dp),
        )
    }

    val selectedLogTask = tasks.firstOrNull { it.id == selectedLogTaskId }
    if (selectedLogTask != null) {
        TaskRunLogSheet(
            task = selectedLogTask,
            onOpenThread = { convId ->
                selectedLogTaskId = null
                onOpenThread(convId)
            },
            onDismiss = { selectedLogTaskId = null },
        )
    }

    if (showCreateSheet) {
        CreateTaskSheet(
            availableModels = availableModels,
            activeModelId = activeModelId,
            availableMcpServers = availableMcpServers,
            existingThreads = existingThreads,
            onDismiss = { showCreateSheet = false },
            onSave = { title, prompt, schedule, model, mcpIds, charging, wifi, deliveryMode, targetThreadId ->
                onCreateTask(
                    title,
                    prompt,
                    schedule,
                    model,
                    mcpIds,
                    charging,
                    wifi,
                    deliveryMode,
                    targetThreadId,
                )
                showCreateSheet = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlannedTaskCard(
    task: ScheduledTaskUi,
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
                    Surface(
                        shape = AgentMeshRadius.BadgeShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = "mcp://$serverId",
                            style = AgentMeshMonoStyles.badge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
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
                    val dotColor = if (task.lastStatus == "Success") {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskRunLogSheet(
    task: ScheduledTaskUi,
    onOpenThread: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val extended = AgentMeshTheme.extendedColors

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
                .padding(bottom = 24.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "EXECUTION RUN LOG",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Surface(
                    shape = AgentMeshRadius.PillShape,
                    color = extended.successContainer,
                ) {
                    Text(
                        text = task.lastStatus,
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.success,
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
                text = "${task.lastRunLabel} · ${task.runLog.durationLabel} · ${task.runLog.tokenCountLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "MCP TOOL TRACE",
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
                            )
                            Text(
                                text = call.latencyLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.success,
                            )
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
                        .height(46.dp),
                ) {
                    Text(stringResource(R.string.tasks_open_full_thread), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CreateTaskSheet(
    availableModels: List<ModelOptionUi>,
    activeModelId: String,
    availableMcpServers: List<McpServerUi>,
    existingThreads: List<ChatThreadUi>,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        prompt: String,
        schedule: String,
        model: String,
        mcpIds: List<String>,
        requireCharging: Boolean,
        requireWifi: Boolean,
        deliveryMode: String,
        targetConversationId: String?,
    ) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scheduleOptions = listOf("Daily · 08:00", "Hourly", "Weekdays · 07:30", "Weekly · Mon", "Manual Only")
    val readyModels = availableModels.filter { it.isConfigured }.take(8)
    val modelChoices = if (readyModels.isNotEmpty()) {
        readyModels.map { it.id to "${it.shortName} (${it.runtime.label})" }
    } else {
        listOf("" to "Active Model")
    }
    val defaultModelKey = modelChoices.firstOrNull { it.first == activeModelId }?.first
        ?: modelChoices.first().first

    val mcpOptions = if (availableMcpServers.isNotEmpty()) {
        availableMcpServers.map { it.id }
    } else {
        listOf("device_time", "app_sandbox_files", "web_fetch")
    }

    var title by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var selectedSchedule by remember { mutableStateOf(scheduleOptions.first()) }
    var selectedModelKey by remember { mutableStateOf(defaultModelKey) }
    val selectedMcp = remember {
        mutableStateListOf<String>().apply {
            val enabledIds = availableMcpServers.filter { it.enabled }.map { it.id }
            addAll(enabledIds.ifEmpty { listOf(mcpOptions.first()) })
        }
    }
    var requireCharging by remember { mutableStateOf(defaultModelKey.startsWith("local::")) }
    var requireWifi by remember { mutableStateOf(!defaultModelKey.startsWith("local::")) }
    var deliveryMode by remember { mutableStateOf("NEW_THREAD") }
    var targetConversationId by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = AgentMeshRadius.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "New Background Task",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            AgentMeshOutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = "Task Title",
                placeholder = "e.g. Evening Inbox Digest",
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

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.tasks_section_cadence),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    scheduleOptions.forEach { option ->
                        FilterChip(
                            selected = selectedSchedule == option,
                            onClick = { selectedSchedule = option },
                            label = { Text(option) },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.tasks_section_model),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    modelChoices.forEach { (modelKey, label) ->
                        FilterChip(
                            selected = selectedModelKey == modelKey,
                            onClick = {
                                selectedModelKey = modelKey
                                if (modelKey.startsWith("local::")) {
                                    requireCharging = true
                                }
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.tasks_section_mcp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    mcpOptions.forEach { mcp ->
                        val checked = selectedMcp.contains(mcp)
                        FilterChip(
                            selected = checked,
                            onClick = {
                                if (checked) selectedMcp.remove(mcp) else selectedMcp.add(mcp)
                            },
                            label = { Text(mcp, style = AgentMeshMonoStyles.badge) },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.tasks_section_delivery),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = requireCharging,
                        onCheckedChange = { requireCharging = it },
                    )
                    Text(stringResource(R.string.tasks_require_charging), style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = requireWifi,
                        onCheckedChange = { requireWifi = it },
                    )
                    Text(stringResource(R.string.tasks_require_wifi), style = MaterialTheme.typography.bodySmall)
                }
            }

            Button(
                onClick = {
                    onSave(
                        title.trim().ifEmpty { "Custom MCP Task" },
                        prompt.trim().ifEmpty { "Run scheduled MCP check and summarize key updates." },
                        selectedSchedule,
                        selectedModelKey,
                        selectedMcp.toList(),
                        requireCharging,
                        requireWifi,
                        deliveryMode,
                        targetConversationId,
                    )
                },
                shape = AgentMeshRadius.PillShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text(stringResource(R.string.tasks_schedule_button), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
