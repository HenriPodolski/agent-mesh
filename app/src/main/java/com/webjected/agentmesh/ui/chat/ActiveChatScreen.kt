package com.webjected.agentmesh.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.images.PersistedGeneratedImage
import com.webjected.agentmesh.data.mcp.LocalMcpToolProvider
import com.webjected.agentmesh.data.mcp.PendingToolApproval
import com.webjected.agentmesh.data.mcp.ToolApprovalDecision
import com.webjected.agentmesh.ui.components.GeneratedImageGallery
import com.webjected.agentmesh.ui.components.GeneratedImagePlaceholderCard
import com.webjected.agentmesh.ui.components.markdown.MarkdownRenderer
import com.webjected.agentmesh.ui.components.markdown.RichCodeBlock
import com.webjected.agentmesh.ui.model.ChatMessageUi
import com.webjected.agentmesh.ui.model.ErrorAction
import com.webjected.agentmesh.ui.model.MessageRole
import com.webjected.agentmesh.ui.model.ToolCallStatus
import com.webjected.agentmesh.ui.model.ToolCallUi
import com.webjected.agentmesh.ui.theme.AgentMeshMonoStyles
import com.webjected.agentmesh.ui.theme.AgentMeshRadius
import com.webjected.agentmesh.ui.theme.AgentMeshTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun ActiveChatScreen(
    messages: List<ChatMessageUi>,
    isStreaming: Boolean,
    modifier: Modifier = Modifier,
    pendingApproval: PendingToolApproval? = null,
    onToolApprovalDecision: (callId: String, decision: ToolApprovalDecision) -> Unit = { _, _ -> },
    onToggleToolAccordion: (String) -> Unit,
    onToggleThinkingAccordion: (String) -> Unit,
    onCopyMessage: (String) -> Unit,
    onRegenerateLast: () -> Unit,
    onShareMessage: (String) -> Unit,
    onExportThreadMarkdown: () -> Unit = {},
    onEditUserMessage: (messageId: String, newPrompt: String) -> Unit = { _, _ -> },
    onErrorAction: (ErrorAction) -> Unit = {},
    onSaveGeneratedImage: (PersistedGeneratedImage) -> Unit = {},
    onShareGeneratedImage: (PersistedGeneratedImage) -> Unit = {},
    onReportMessage: (ChatMessageUi) -> Unit = {},
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var editingMessage by remember { mutableStateOf<ChatMessageUi?>(null) }
    var autoFollow by remember { mutableStateOf(true) }
    var isAnimatingJump by remember { mutableStateOf(false) }
    var jumpToBottomJob by remember { mutableStateOf<Job?>(null) }

    val latestMessages = rememberUpdatedState(messages)
    val latestPendingApproval = rememberUpdatedState(pendingApproval)

    val isAtBottom by remember {
        derivedStateOf { !listState.canScrollForward }
    }

    // Only genuine user upward drag pauses auto-follow; programmatic scrolls never interfere.
    val userScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (
                    source == NestedScrollSource.UserInput &&
                    ChatScrollPolicy.shouldPauseAutoFollowOnUserScroll(available.y)
                ) {
                    autoFollow = false
                    jumpToBottomJob?.cancel()
                    jumpToBottomJob = null
                    isAnimatingJump = false
                }
                return Offset.Zero
            }
        }
    }

    // Re-engage auto-follow once the user scrolls all the way back to the bottom.
    LaunchedEffect(listState) {
        snapshotFlow { listState.canScrollForward }
            .collect { canScrollForward ->
                if (ChatScrollPolicy.shouldResumeAutoFollow(canScrollForward)) {
                    autoFollow = true
                }
            }
    }

    // When switching threads or initially loading messages, land cleanly at the absolute bottom.
    LaunchedEffect(messages.firstOrNull()?.id) {
        if (messages.isNotEmpty()) {
            autoFollow = true
            jumpToBottomJob?.cancel()
            jumpToBottomJob = null
            isAnimatingJump = false
            listState.scrollToItem(ChatScrollPolicy.bottomAnchorIndex(messages.size))
        }
    }

    // Re-engage auto-follow whenever the user submits or edits a prompt (even if Room emits
    // both the user prompt and assistant stub in a single batch).
    val latestUserMessageId = messages.lastOrNull { it.role == MessageRole.USER }?.id
    LaunchedEffect(latestUserMessageId) {
        if (latestUserMessageId != null && messages.isNotEmpty()) {
            autoFollow = true
            jumpToBottomJob?.cancel()
            jumpToBottomJob = null
            isAnimatingJump = false
            listState.scrollToItem(ChatScrollPolicy.bottomAnchorIndex(messages.size))
        }
    }

    // Smoothly keep the bottom anchor flush with the viewport as tokens, thinking, tools, or IME resize grow.
    LaunchedEffect(listState) {
        snapshotFlow {
            val currentMessages = latestMessages.value
            val last = currentMessages.lastOrNull()
            ChatScrollSnapshot(
                messageCount = currentMessages.size,
                lastMessageContentKey = (last?.text?.length ?: 0) +
                    (last?.thinkingText?.length ?: 0) +
                    (last?.generatedImages?.size ?: 0) * 1000,
                lastMessageToolCount = last?.allToolCalls?.size ?: 0,
                pendingApprovalId = latestPendingApproval.value?.callId,
                canScrollForward = listState.canScrollForward,
                viewportEndOffset = listState.layoutInfo.viewportEndOffset,
                autoFollow = autoFollow,
                isAnimatingJump = isAnimatingJump,
            )
        }.collect { snap ->
            if (ChatScrollPolicy.shouldSnapToBottom(snap)) {
                listState.scrollToItem(ChatScrollPolicy.bottomAnchorIndex(snap.messageCount))
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(userScrollConnection),
        ) {
            itemsIndexed(
                items = messages,
                key = { _, msg -> msg.id },
                contentType = { _, msg -> msg.role },
            ) { index, message ->
                val isLastStreaming = isStreaming && index == messages.lastIndex && message.role == MessageRole.ASSISTANT
                if (message.role == MessageRole.USER) {
                    UserMessageBubble(
                        message = message,
                        canEdit = !isStreaming,
                        onEditClick = { editingMessage = message },
                    )
                } else {
                    val precedingUserMessage = if (message.isStopped && !isLastStreaming) {
                        messages.subList(0, index).lastOrNull { it.role == MessageRole.USER }
                    } else {
                        null
                    }
                    AssistantEditorialMessage(
                        message = message,
                        isStreaming = isLastStreaming,
                        pendingApproval = if (isLastStreaming) pendingApproval else null,
                        onToolApprovalDecision = onToolApprovalDecision,
                        onToggleTool = { onToggleToolAccordion(message.id) },
                        onToggleThinking = { onToggleThinkingAccordion(message.id) },
                        onCopy = { onCopyMessage(message.text) },
                        onCopyCode = onCopyMessage,
                        // Regenerating replaces the newest answer, so older ones must not offer it.
                        onRegenerate = onRegenerateLast.takeIf { index == messages.lastIndex && !isStreaming },
                        onShare = { onShareMessage(message.text) },
                        onExportMarkdown = onExportThreadMarkdown,
                        onErrorAction = onErrorAction,
                        onSaveGeneratedImage = onSaveGeneratedImage,
                        onShareGeneratedImage = onShareGeneratedImage,
                        onReport = { onReportMessage(message) },
                        onEditPrompt = precedingUserMessage?.let { target ->
                            { editingMessage = target }
                        },
                    )
                }
            }
            if (messages.isNotEmpty()) {
                item(key = ChatScrollPolicy.BOTTOM_ANCHOR_KEY, contentType = "bottom_anchor") {
                    Spacer(modifier = Modifier.height(1.dp))
                }
            }
        }

        AnimatedVisibility(
            visible = !isAtBottom && messages.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
        ) {
            Surface(
                onClick = {
                    autoFollow = true
                    jumpToBottomJob?.cancel()
                    jumpToBottomJob = scope.launch {
                        isAnimatingJump = true
                        try {
                            val currentSize = latestMessages.value.size
                            if (currentSize > 0) {
                                listState.animateScrollToItem(ChatScrollPolicy.bottomAnchorIndex(currentSize))
                                // Guarantee flush arrival even if streaming tokens or tall items shifted bounds mid-animation.
                                if (autoFollow && listState.canScrollForward) {
                                    listState.scrollToItem(ChatScrollPolicy.bottomAnchorIndex(latestMessages.value.size))
                                }
                            }
                        } finally {
                            isAnimatingJump = false
                        }
                    }
                },
                shape = AgentMeshRadius.PillShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(
                    AgentMeshRadius.HairlineWidth,
                    MaterialTheme.colorScheme.outline,
                ),
                shadowElevation = 4.dp,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.chat_jump_to_bottom),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    val targetEdit = editingMessage
    if (targetEdit != null) {
        var draft by remember(targetEdit.id) { mutableStateOf(targetEdit.text) }
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text(stringResource(R.string.chat_edit_message_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.chat_edit_message_subtitle))
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        minLines = 2,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onEditUserMessage(targetEdit.id, draft)
                        editingMessage = null
                    },
                    enabled = draft.isNotBlank(),
                ) {
                    Text(stringResource(R.string.chat_save_and_send))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingMessage = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun UserMessageBubble(
    message: ChatMessageUi,
    canEdit: Boolean,
    onEditClick: () -> Unit,
) {
    BoxWithConstraints(
        contentAlignment = Alignment.CenterEnd,
        modifier = Modifier.fillMaxWidth(),
    ) {
        val maxBubbleWidth = minOf(maxWidth * 0.82f, 560.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (canEdit) {
                IconButton(
                    onClick = onEditClick,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.cd_edit_branch),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Surface(
                shape = AgentMeshRadius.UserBubbleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.widthIn(max = maxBubbleWidth),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (message.attachments.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(bottom = 6.dp),
                        ) {
                            message.attachments.forEach { attachment ->
                                Surface(
                                    shape = AgentMeshRadius.BadgeShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.7f),
                                ) {
                                    Text(
                                        text = "${attachment.name} · ${attachment.mimeLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantEditorialMessage(
    message: ChatMessageUi,
    isStreaming: Boolean,
    pendingApproval: PendingToolApproval?,
    onToolApprovalDecision: (callId: String, decision: ToolApprovalDecision) -> Unit,
    onToggleTool: () -> Unit,
    onToggleThinking: () -> Unit,
    onCopy: () -> Unit,
    onCopyCode: (String) -> Unit,
    onRegenerate: (() -> Unit)?,
    onShare: () -> Unit,
    onExportMarkdown: () -> Unit,
    onErrorAction: (ErrorAction) -> Unit,
    onSaveGeneratedImage: (PersistedGeneratedImage) -> Unit,
    onShareGeneratedImage: (PersistedGeneratedImage) -> Unit,
    onReport: () -> Unit = {},
    onEditPrompt: (() -> Unit)? = null,
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val toolCalls = message.allToolCalls

    Column(modifier = Modifier.fillMaxWidth()) {
        if (!message.thinkingText.isNullOrBlank()) {
            ThinkingAccordionCard(
                thinkingText = message.thinkingText,
                seconds = message.thinkingSeconds ?: 1,
                isThinkingActive = isStreaming && message.text.isBlank(),
                expanded = message.thinkingExpanded,
                onToggle = onToggleThinking,
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (toolCalls.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                toolCalls.forEachIndexed { idx, tc ->
                    var localExpanded by remember(message.id, idx, tc.expanded) {
                        mutableStateOf(tc.expanded)
                    }
                    McpToolExecutionCard(
                        toolCall = tc.copy(expanded = localExpanded),
                        onToggle = {
                            localExpanded = !localExpanded
                            if (idx == 0) onToggleTool()
                        },
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (pendingApproval != null) {
            ToolApprovalCard(
                approval = pendingApproval,
                onDecision = { decision -> onToolApprovalDecision(pendingApproval.callId, decision) },
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (message.text.isNotEmpty()) {
            MarkdownRenderer(
                markdown = message.text,
                isStreaming = isStreaming && pendingApproval == null,
                onCopyCode = onCopyCode,
            )
        } else if (isStreaming &&
            pendingApproval == null &&
            toolCalls.isEmpty() &&
            message.thinkingText.isNullOrBlank() &&
            !message.isGeneratingImage &&
            message.generatedImages.isEmpty()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                LinearProgressIndicator(
                    color = AgentMeshTheme.extendedColors.glacierAccent,
                    trackColor = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .width(72.dp)
                        .height(3.dp)
                        .clip(AgentMeshRadius.PillShape),
                )
                Text(
                    text = stringResource(R.string.chat_generating),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (!isStreaming &&
            message.isStopped &&
            message.errorMessage.isNullOrBlank() &&
            message.generatedImages.isEmpty()
        ) {
            Text(
                text = stringResource(R.string.chat_response_stopped),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (message.generatedImages.isNotEmpty()) {
            if (message.text.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
            }
            GeneratedImageGallery(
                images = message.generatedImages,
                onSaveImage = onSaveGeneratedImage,
                onShareImage = onShareGeneratedImage,
            )
        } else if (isStreaming && message.isGeneratingImage && pendingApproval == null) {
            if (message.text.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
            }
            GeneratedImagePlaceholderCard()
        }

        if (!isStreaming && message.isStopped && onEditPrompt != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                onClick = onEditPrompt,
                shape = AgentMeshRadius.PillShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(
                    AgentMeshRadius.HairlineWidth,
                    MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.chat_edit_prompt),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }

        if (message.codeBlock != null) {
            Spacer(modifier = Modifier.height(12.dp))
            RichCodeBlock(
                language = message.codeBlock.language,
                code = message.codeBlock.code,
                isDark = isDark,
                onCopy = { onCopyCode(message.codeBlock.code) },
            )
        }

        if (!message.errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            ActionableErrorCard(
                message = message.errorMessage,
                primaryAction = message.errorAction,
                onPrimaryAction = onErrorAction,
                onRetry = onRegenerate,
            )
        }

        if (!isStreaming) {
            val haptics = LocalHapticFeedback.current
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCopy()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.action_copy),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    if (onRegenerate != null) {
                        IconButton(onClick = onRegenerate) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.cd_regenerate),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    IconButton(onClick = onShare) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.share_response_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onExportMarkdown) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = stringResource(R.string.cd_export_markdown),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onReport) {
                        Icon(
                            imageVector = Icons.Outlined.Flag,
                            contentDescription = stringResource(R.string.cd_report_output),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                if (message.telemetry.isNotBlank()) {
                    Surface(
                        shape = AgentMeshRadius.BadgeShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Text(
                            text = message.telemetry,
                            style = AgentMeshMonoStyles.badge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolApprovalCard(
    approval: PendingToolApproval,
    onDecision: (ToolApprovalDecision) -> Unit,
) {
    val borderColor = if (approval.isDestructive) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    }
    val containerColor = if (approval.isDestructive) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    }

    Surface(
        shape = AgentMeshRadius.ToolCardShape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Icon(
                    imageVector = if (approval.isDestructive) Icons.Rounded.WarningAmber else Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = if (approval.isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            if (approval.isDestructive) R.string.chat_tool_approval_destructive else R.string.chat_tool_approval_title,
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = approval.serverUri,
                        style = AgentMeshMonoStyles.toolUri,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Surface(
                shape = AgentMeshRadius.BadgeShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        text = stringResource(R.string.chat_tool_args),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val previewArgs = approval.argumentsJson.ifBlank { "{}" }.let { raw ->
                        if (raw.length > 2000) raw.take(2000) + "\n…" else raw
                    }
                    Text(
                        text = previewArgs,
                        style = AgentMeshMonoStyles.jsonPayload,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .heightIn(max = 160.dp)
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState()),
                    )
                }
            }

            if (approval.serverId == LocalMcpToolProvider.SERVER_WEB_FETCH) {
                Text(
                    text = stringResource(R.string.chat_tool_approval_web_fetch_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val approvalHaptics = LocalHapticFeedback.current
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Assertive },
            ) {
                Button(
                    onClick = {
                        approvalHaptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onDecision(ToolApprovalDecision.APPROVE_ONCE)
                    },
                    shape = AgentMeshRadius.PillShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.chat_approve_once), style = MaterialTheme.typography.labelMedium)
                }

                if (!approval.isDestructive) {
                    FilledTonalButton(
                        onClick = {
                            approvalHaptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onDecision(ToolApprovalDecision.ALWAYS_ALLOW_THREAD)
                        },
                        shape = AgentMeshRadius.PillShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(stringResource(R.string.chat_always_allow_thread), style = MaterialTheme.typography.labelMedium)
                    }
                }

                OutlinedButton(
                    onClick = {
                        approvalHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDecision(ToolApprovalDecision.DENY)
                    },
                    shape = AgentMeshRadius.PillShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(stringResource(R.string.action_deny), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun ActionableErrorCard(
    message: String,
    primaryAction: ErrorAction?,
    onPrimaryAction: (ErrorAction) -> Unit,
    onRetry: (() -> Unit)?,
) {
    Surface(
        shape = AgentMeshRadius.ToolCardShape,
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(18.dp),
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f),
                )
            }

            // An older error with nothing left to do is just a record of what happened.
            if (primaryAction == null && onRetry == null) return@Column

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (primaryAction != null) {
                    Button(
                        onClick = { onPrimaryAction(primaryAction) },
                        shape = AgentMeshRadius.PillShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(stringResource(primaryAction.labelRes), style = MaterialTheme.typography.labelMedium)
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    if (onRetry != null) {
                        TextButton(onClick = onRetry) {
                            Text(
                                text = stringResource(R.string.action_retry),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                } else if (onRetry != null) {
                    Button(
                        onClick = onRetry,
                        shape = AgentMeshRadius.PillShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(stringResource(R.string.action_retry), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ThinkingAccordionCard(
    thinkingText: String,
    seconds: Int,
    isThinkingActive: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "thinking_chevron",
    )

    Surface(
        onClick = onToggle,
        shape = AgentMeshRadius.ToolCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = AgentMeshTheme.extendedColors.glacierAccent,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(
                        if (isThinkingActive) R.string.chat_thinking_active else R.string.chat_thought_seconds,
                        seconds,
                    ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(if (expanded) R.string.cd_collapse else R.string.cd_expand),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(chevronRotation),
                )
            }
            if (isThinkingActive) {
                LinearProgressIndicator(
                    color = AgentMeshTheme.extendedColors.glacierAccent,
                    trackColor = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column {
                    HorizontalDivider(
                        thickness = AgentMeshRadius.HairlineWidth,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Text(
                        text = thinkingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun McpToolExecutionCard(
    toolCall: ToolCallUi,
    onToggle: () -> Unit,
) {
    val extended = AgentMeshTheme.extendedColors
    val chevronRotation by animateFloatAsState(
        targetValue = if (toolCall.expanded) 180f else 0f,
        label = "tool_chevron",
    )

    val (dotColor, badgeBg, badgeFg) = when (toolCall.status) {
        ToolCallStatus.AWAITING_APPROVAL -> Triple(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        ToolCallStatus.RUNNING -> Triple(
            extended.glacierAccent,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        ToolCallStatus.SUCCESS -> Triple(
            extended.success,
            extended.successContainer,
            extended.success,
        )
        ToolCallStatus.ERROR, ToolCallStatus.DENIED -> Triple(
            MaterialTheme.colorScheme.error,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.error,
        )
    }

    Surface(
        onClick = onToggle,
        shape = AgentMeshRadius.ToolCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    val splitIdx = toolCall.uri.lastIndexOf(" · ")
                    if (splitIdx > 0) {
                        val rawServer = toolCall.uri.substring(0, splitIdx)
                            .replace("mcp://android.builtin/", "mcp://")
                        val toolName = toolCall.uri.substring(splitIdx + 3)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = toolName,
                                style = AgentMeshMonoStyles.toolUri,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = rawServer,
                                style = AgentMeshMonoStyles.jsonPayload,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Text(
                            text = toolCall.uri,
                            style = AgentMeshMonoStyles.toolUri,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = AgentMeshRadius.PillShape,
                        color = badgeBg,
                    ) {
                        val badgeText = if (toolCall.latencyLabel.isNotBlank() && toolCall.status == ToolCallStatus.SUCCESS) {
                            "${stringResource(toolCall.status.labelRes)} · ${toolCall.latencyLabel}"
                        } else {
                            stringResource(toolCall.status.labelRes)
                        }
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(if (toolCall.expanded) R.string.cd_collapse else R.string.cd_expand),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(chevronRotation),
                    )
                }
            }

            if (toolCall.status == ToolCallStatus.RUNNING) {
                LinearProgressIndicator(
                    color = extended.glacierAccent,
                    trackColor = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                )
            }

            AnimatedVisibility(visible = toolCall.expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    HorizontalDivider(
                        thickness = AgentMeshRadius.HairlineWidth,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.chat_tool_args),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Surface(
                            shape = AgentMeshRadius.BadgeShape,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = toolCall.argsJson.ifBlank { "{}" },
                                style = AgentMeshMonoStyles.jsonPayload,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .horizontalScroll(rememberScrollState())
                                    .padding(10.dp),
                            )
                        }
                    }

                    if (!toolCall.resultJson.isNullOrBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.chat_tool_output),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Surface(
                                shape = AgentMeshRadius.BadgeShape,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = toolCall.resultJson.take(4000),
                                    style = AgentMeshMonoStyles.jsonPayload,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .horizontalScroll(rememberScrollState())
                                        .padding(10.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
