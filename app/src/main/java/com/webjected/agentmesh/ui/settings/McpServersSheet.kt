package com.webjected.agentmesh.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.mcp.LocalMcpToolProvider
import com.webjected.agentmesh.ui.components.AgentMeshOutlinedTextField
import com.webjected.agentmesh.ui.model.McpFormFeedback
import com.webjected.agentmesh.ui.model.McpPermissionMode
import com.webjected.agentmesh.ui.model.McpServerUi
import com.webjected.agentmesh.ui.theme.AgentMeshMonoStyles
import com.webjected.agentmesh.ui.theme.AgentMeshRadius
import com.webjected.agentmesh.ui.theme.AgentMeshTheme

private sealed interface McpSheetView {
    data object List : McpSheetView
    data class Form(val editing: McpServerUi?) : McpSheetView
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun McpServersSheet(
    servers: List<McpServerUi>,
    formFeedback: McpFormFeedback,
    browserMaxSteps: Int,
    browserPersistCookies: Boolean,
    onBrowserMaxStepsChange: (Int) -> Unit,
    onBrowserPersistCookiesChange: (Boolean) -> Unit,
    onToggleServer: (String) -> Unit,
    onSaveRemoteServer: (
        existingId: String?,
        name: String,
        url: String,
        bearerToken: String?,
        permissionMode: McpPermissionMode,
    ) -> Unit,
    onUpdatePermissionMode: (serverId: String, mode: McpPermissionMode) -> Unit,
    onDeleteServer: (String) -> Unit,
    onClearFeedback: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val extended = AgentMeshTheme.extendedColors
    var currentView by remember { mutableStateOf<McpSheetView>(McpSheetView.List) }
    var lastClosedNonce by remember { mutableIntStateOf(formFeedback.closeFormNonce) }

    LaunchedEffect(formFeedback.closeFormNonce) {
        if (formFeedback.closeFormNonce != lastClosedNonce) {
            lastClosedNonce = formFeedback.closeFormNonce
            currentView = McpSheetView.List
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = AgentMeshRadius.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 24.dp),
        ) {
            when (val view = currentView) {
                is McpSheetView.List -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.mcp_sheet_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Button(
                            onClick = {
                                onClearFeedback()
                                currentView = McpSheetView.Form(editing = null)
                            },
                            shape = AgentMeshRadius.PillShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.action_add), style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    servers.forEach { server ->
                        Surface(
                            onClick = {
                                onClearFeedback()
                                currentView = McpSheetView.Form(editing = server)
                            },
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
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (server.enabled) extended.success else MaterialTheme.colorScheme.outline,
                                                ),
                                        )
                                        Text(
                                            text = server.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        Surface(
                                            shape = AgentMeshRadius.BadgeShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        ) {
                                            Text(
                                                text = pluralStringResource(
                                                    R.plurals.mcp_tools_count,
                                                    server.toolCount,
                                                    server.toolCount,
                                                ),
                                                style = AgentMeshMonoStyles.badge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = server.url,
                                        style = AgentMeshMonoStyles.jsonPayload,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.mcp_tap_to_configure,
                                            stringResource(server.permissionMode.labelRes),
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = server.enabled,
                                    onCheckedChange = { onToggleServer(server.id) },
                                )
                            }
                        }
                    }
                }

                is McpSheetView.Form -> {
                    McpServerFormView(
                        editing = view.editing,
                        feedback = formFeedback,
                        browserMaxSteps = browserMaxSteps,
                        browserPersistCookies = browserPersistCookies,
                        onBrowserMaxStepsChange = onBrowserMaxStepsChange,
                        onBrowserPersistCookiesChange = onBrowserPersistCookiesChange,
                        onBack = {
                            onClearFeedback()
                            currentView = McpSheetView.List
                        },
                        onSaveRemote = { name, url, token, mode ->
                            onSaveRemoteServer(view.editing?.id, name, url, token, mode)
                        },
                        onUpdateBuiltInMode = { id, mode ->
                            onUpdatePermissionMode(id, mode)
                            currentView = McpSheetView.List
                        },
                        onDelete = { id -> onDeleteServer(id) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.McpServerFormView(
    editing: McpServerUi?,
    feedback: McpFormFeedback,
    browserMaxSteps: Int,
    browserPersistCookies: Boolean,
    onBrowserMaxStepsChange: (Int) -> Unit,
    onBrowserPersistCookiesChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSaveRemote: (name: String, url: String, bearerToken: String?, mode: McpPermissionMode) -> Unit,
    onUpdateBuiltInMode: (serverId: String, mode: McpPermissionMode) -> Unit,
    onDelete: (String) -> Unit,
) {
    val isBuiltIn = editing?.isBuiltIn == true
    var url by remember(editing?.id) { mutableStateOf(editing?.url ?: "") }
    var bearerToken by remember(editing?.id) { mutableStateOf("") }
    var name by remember(editing?.id) { mutableStateOf(editing?.name ?: "") }
    var permissionMode by remember(editing?.id) {
        mutableStateOf(editing?.permissionMode ?: McpPermissionMode.AUTO_READ_ONLY)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = when {
                isBuiltIn -> editing.name
                editing != null -> stringResource(R.string.action_edit_named, editing.name)
                else -> stringResource(R.string.mcp_add_server)
            },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }

    if (!isBuiltIn) {
        AgentMeshOutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = stringResource(R.string.mcp_server_url),
            placeholder = "https://mcp.example.com/mcp",
            supportingText = stringResource(serverUrlHint(LocalContext.current, url, R.string.mcp_server_url_hint)),
            textStyle = AgentMeshMonoStyles.toolUri,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Next,
            ),
        )

        AgentMeshOutlinedTextField(
            value = bearerToken,
            onValueChange = { bearerToken = it },
            label = stringResource(R.string.mcp_token),
            placeholder = if (editing?.hasStoredToken == true) "••••••••••••••••" else stringResource(R.string.mcp_paste_token),
            supportingText = if (editing?.hasStoredToken == true) {
                stringResource(R.string.mcp_keep_token)
            } else {
                stringResource(R.string.mcp_token_hint)
            },
            visualTransformation = PasswordVisualTransformation(),
            textStyle = AgentMeshMonoStyles.toolUri,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Next,
            ),
        )

        if (editing != null || name.isNotBlank()) {
            AgentMeshOutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = stringResource(R.string.field_display_name),
                placeholder = stringResource(R.string.mcp_name_example),
                supportingText = stringResource(R.string.field_optional),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
        }
    } else {
        Text(
            text = editing.url,
            style = AgentMeshMonoStyles.jsonPayload,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.mcp_policy_title),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)) {
            val options = listOf(
                McpPermissionMode.AUTO_READ_ONLY to stringResource(R.string.mcp_policy_readonly),
                McpPermissionMode.ALWAYS_ASK to stringResource(R.string.mcp_policy_always_ask),
                McpPermissionMode.FULL_AUTO to stringResource(R.string.mcp_policy_full_auto),
            )
            options.forEachIndexed { idx, (mode, label) ->
                SegmentedButton(
                    selected = permissionMode == mode,
                    onClick = { permissionMode = mode },
                    shape = SegmentedButtonDefaults.itemShape(idx, options.size),
                    modifier = Modifier.fillMaxHeight(),
                    icon = {}, // the check mark leaves too little room for longer translations
                    label = { Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium) },
                )
            }
        }
    }

    if (editing?.id == LocalMcpToolProvider.SERVER_DEVICE_BROWSER) {
        Surface(
            shape = AgentMeshRadius.ListRowShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                AgentMeshRadius.HairlineWidth,
                MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(14.dp),
            ) {
                Text(
                    text = stringResource(R.string.mcp_browser_guardrails_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.mcp_browser_step_cap, browserMaxSteps),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val stepChipColors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(5, 10, 15, 20).forEach { steps ->
                            FilterChip(
                                selected = browserMaxSteps == steps,
                                onClick = { onBrowserMaxStepsChange(steps) },
                                colors = stepChipColors,
                                label = { Text("$steps", style = MaterialTheme.typography.labelMedium) },
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = browserPersistCookies,
                            role = Role.Switch,
                            onValueChange = onBrowserPersistCookiesChange,
                        ),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.mcp_browser_keep_cookies_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.mcp_browser_keep_cookies_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = browserPersistCookies,
                        onCheckedChange = null,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
        }
    }

    if (!feedback.errorMessage.isNullOrBlank()) {
        Surface(
            shape = AgentMeshRadius.CodeBlockShape,
            color = MaterialTheme.colorScheme.errorContainer,
            border = BorderStroke(
                AgentMeshRadius.HairlineWidth,
                MaterialTheme.colorScheme.error.copy(alpha = 0.5f),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = feedback.errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(12.dp),
            )
        }
    }

    Button(
        onClick = {
            if (isBuiltIn) {
                onUpdateBuiltInMode(editing.id, permissionMode)
            } else {
                onSaveRemote(name, url, bearerToken.takeIf { it.isNotBlank() }, permissionMode)
            }
        },
        enabled = !feedback.isBusy && (isBuiltIn || url.isNotBlank()),
        shape = AgentMeshRadius.PillShape,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
    ) {
        if (feedback.isBusy) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.mcp_connecting))
        } else {
            Text(
                text = when {
                    isBuiltIn -> stringResource(R.string.mcp_save_policy)
                    editing != null -> stringResource(R.string.mcp_save_refresh)
                    else -> stringResource(R.string.mcp_connect)
                },
            )
        }
    }

    if (editing != null && !isBuiltIn) {
        TextButton(
            onClick = { onDelete(editing.id) },
            enabled = !feedback.isBusy,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.mcp_remove), color = MaterialTheme.colorScheme.error)
        }
    }
}
