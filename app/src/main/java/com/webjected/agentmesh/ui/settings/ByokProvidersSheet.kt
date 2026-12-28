package com.webjected.agentmesh.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import com.webjected.agentmesh.ui.components.AgentMeshOutlinedTextField
import com.webjected.agentmesh.ui.model.ByokPreset
import com.webjected.agentmesh.ui.model.ByokProviderUi
import com.webjected.agentmesh.ui.model.ProviderFormFeedback
import com.webjected.agentmesh.ui.theme.AgentMeshMonoStyles
import com.webjected.agentmesh.ui.theme.AgentMeshRadius
import com.webjected.agentmesh.ui.theme.AgentMeshTheme

private sealed interface ByokSheetView {
    data object List : ByokSheetView
    data object PickPreset : ByokSheetView
    data class Form(
        val preset: ByokPreset,
        val editing: ByokProviderUi? = null,
    ) : ByokSheetView
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ByokProvidersSheet(
    providers: List<ByokProviderUi>,
    highlightedProviderId: String?,
    formFeedback: ProviderFormFeedback,
    onConnectAndSave: (
        existingId: String?,
        preset: ByokPreset,
        displayName: String,
        rawBaseUrl: String,
        newApiKey: String?,
        forcedProviderType: String?,
        customModelId: String?,
        allowSelfSignedTls: Boolean,
        forceHttp11: Boolean,
    ) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onClearFeedback: () -> Unit,
    onStartOpenRouterSignIn: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var currentView by remember {
        val matching = highlightedProviderId?.let { targetId ->
            providers.firstOrNull { it.id == targetId }
        }
        mutableStateOf<ByokSheetView>(
            if (matching != null) {
                ByokSheetView.Form(
                    preset = presetForProviderId(matching.id),
                    editing = matching,
                )
            } else {
                ByokSheetView.List
            },
        )
    }
    var lastClosedNonce by remember { mutableIntStateOf(formFeedback.closeFormNonce) }

    // Return to the clean configured list whenever a save/connect/delete finishes successfully
    LaunchedEffect(formFeedback.closeFormNonce) {
        if (formFeedback.closeFormNonce != lastClosedNonce) {
            lastClosedNonce = formFeedback.closeFormNonce
            currentView = ByokSheetView.List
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
                is ByokSheetView.List -> {
                    ByokConfiguredListView(
                        providers = providers,
                        onAddClick = {
                            onClearFeedback()
                            currentView = ByokSheetView.PickPreset
                        },
                        onEditProvider = { provider ->
                            onClearFeedback()
                            val preset = presetForProviderId(provider.id)
                            currentView = ByokSheetView.Form(preset = preset, editing = provider)
                        },
                    )
                }

                is ByokSheetView.PickPreset -> {
                    ByokPresetPickerView(
                        existingIds = providers.map { it.id }.toSet(),
                        onBack = { currentView = ByokSheetView.List },
                        onSelectPreset = { preset ->
                            onClearFeedback()
                            val existing = if (!preset.allowMultiple) {
                                providers.firstOrNull { it.id == preset.idPrefix }
                            } else {
                                null
                            }
                            currentView = ByokSheetView.Form(preset = preset, editing = existing)
                        },
                    )
                }

                is ByokSheetView.Form -> {
                    ByokProviderFormView(
                        preset = view.preset,
                        editing = view.editing,
                        feedback = formFeedback,
                        onBack = {
                            onClearFeedback()
                            currentView = if (view.editing != null) ByokSheetView.List else ByokSheetView.PickPreset
                        },
                        onSubmit = { name, url, apiKey, forcedType, customModel, selfSigned, http11 ->
                            onConnectAndSave(
                                view.editing?.id,
                                view.preset,
                                name,
                                url,
                                apiKey,
                                forcedType,
                                customModel,
                                selfSigned,
                                http11,
                            )
                        },
                        onDelete = { id -> onDeleteProvider(id) },
                        onStartOpenRouterSignIn = onStartOpenRouterSignIn,
                        onOpenExternalUrl = onOpenExternalUrl,
                    )
                }
            }
        }
    }
}

@Composable
private fun ByokConfiguredListView(
    providers: List<ByokProviderUi>,
    onAddClick: () -> Unit,
    onEditProvider: (ByokProviderUi) -> Unit,
) {
    val extended = AgentMeshTheme.extendedColors

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.settings_byok_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Button(
            onClick = onAddClick,
            shape = AgentMeshRadius.PillShape,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(R.string.action_add), style = MaterialTheme.typography.labelMedium)
        }
    }

    if (providers.isEmpty()) {
        Surface(
            shape = AgentMeshRadius.ListRowShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
            ) {
                Text(
                    text = stringResource(R.string.byok_empty_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.byok_empty_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Button(
                    onClick = onAddClick,
                    shape = AgentMeshRadius.PillShape,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.byok_add_provider))
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            providers.forEach { provider ->
                Surface(
                    onClick = { onEditProvider(provider) },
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
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = provider.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Surface(
                                    shape = AgentMeshRadius.BadgeShape,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    Text(
                                        text = provider.protocolLabel(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = provider.baseUrl,
                                style = AgentMeshMonoStyles.jsonPayload,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(5.dp))
                            Surface(
                                shape = AgentMeshRadius.PillShape,
                                color = extended.successContainer,
                            ) {
                                Text(
                                    text = provider.statusLabel(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.onSuccessContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        OutlinedButton(
                            onClick = { onEditProvider(provider) },
                            shape = AgentMeshRadius.PillShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.action_edit_named, provider.name),
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.action_edit), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ByokPresetPickerView(
    existingIds: Set<String>,
    onBack: () -> Unit,
    onSelectPreset: (ByokPreset) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = stringResource(R.string.byok_add_provider),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }

    Text(
        text = stringResource(R.string.byok_preset_intro),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ByokPreset.entries.forEach { preset ->
            val alreadyConfigured = !preset.allowMultiple && preset.idPrefix in existingIds
            Surface(
                onClick = { onSelectPreset(preset) },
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
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = preset.displayTitle(),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (alreadyConfigured) {
                                Surface(
                                    shape = AgentMeshRadius.BadgeShape,
                                    color = AgentMeshTheme.extendedColors.successContainer,
                                ) {
                                    Text(
                                        text = stringResource(R.string.byok_configured),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AgentMeshTheme.extendedColors.onSuccessContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(preset.subtitleRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.ByokProviderFormView(
    preset: ByokPreset,
    editing: ByokProviderUi?,
    feedback: ProviderFormFeedback,
    onBack: () -> Unit,
    onSubmit: (
        name: String,
        url: String,
        apiKey: String?,
        forcedProviderType: String?,
        customModelId: String?,
        allowSelfSignedTls: Boolean,
        forceHttp11: Boolean,
    ) -> Unit,
    onDelete: (String) -> Unit,
    onStartOpenRouterSignIn: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    val isEditing = editing != null
    var displayName by remember(editing?.id, preset) { mutableStateOf(editing?.name ?: "") }
    var baseUrl by remember(editing?.id, preset) { mutableStateOf(editing?.baseUrl ?: preset.defaultBaseUrl) }
    var apiKey by remember(editing?.id, preset) { mutableStateOf("") }
    var showManualKeyForOpenRouter by remember(editing?.id, preset) { mutableStateOf(isEditing) }
    var showCustomUrlForPreset by remember(editing?.id, preset) {
        mutableStateOf(preset == ByokPreset.CUSTOM || isEditing)
    }
    var forcedType by remember(editing?.id, preset) {
        mutableStateOf<String?>(editing?.providerType ?: preset.fixedProtocol)
    }
    var customModelId by remember(editing?.id, preset) { mutableStateOf("") }
    var allowSelfSignedTls by remember(editing?.id, preset) { mutableStateOf(editing?.allowSelfSignedTls ?: false) }
    var forceHttp11 by remember(editing?.id, preset) { mutableStateOf(editing?.forceHttp11 ?: false) }
    var showAdvancedFallback by remember(editing?.id, preset) { mutableStateOf(false) }

    val revealFallback = showAdvancedFallback || feedback.showManualFallback || isEditing

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (isEditing) {
                    stringResource(R.string.action_edit_named, editing.name)
                } else {
                    stringResource(R.string.action_add_named, preset.displayTitle())
                },
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (preset.consoleKeyUrl != null && preset != ByokPreset.OPENROUTER) {
            TextButton(onClick = { onOpenExternalUrl(preset.consoleKeyUrl) }) {
                Text(stringResource(R.string.byok_get_key))
                Spacer(modifier = Modifier.width(3.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }

    // OpenRouter 1-Tap Sign-In (zero fields needed!)
    if (preset == ByokPreset.OPENROUTER) {
        Button(
            onClick = onStartOpenRouterSignIn,
            enabled = !feedback.isBusy,
            shape = AgentMeshRadius.PillShape,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Login,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(if (isEditing) R.string.byok_reconnect_openrouter else R.string.byok_signin_openrouter),
                style = MaterialTheme.typography.labelLarge,
            )
        }

        if (!showManualKeyForOpenRouter) {
            TextButton(
                onClick = { showManualKeyForOpenRouter = true },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text(stringResource(R.string.byok_paste_manually))
            }
        }
    }

    val showKeyAndUrlFields = preset != ByokPreset.OPENROUTER || showManualKeyForOpenRouter

    if (showKeyAndUrlFields) {
        if (showCustomUrlForPreset) {
            AgentMeshOutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = stringResource(if (preset == ByokPreset.CUSTOM) R.string.byok_endpoint_url else R.string.byok_base_url),
                placeholder = "https://api.example.com/v1",
                supportingText = stringResource(
                    serverUrlHint(
                        context = LocalContext.current,
                        url = baseUrl,
                        default = if (preset == ByokPreset.CUSTOM) R.string.byok_endpoint_hint else R.string.byok_base_url_hint,
                    ),
                ),
                trailingIcon = if (preset.defaultBaseUrl.isNotBlank() && baseUrl.trim() != preset.defaultBaseUrl) {
                    {
                        IconButton(onClick = { baseUrl = preset.defaultBaseUrl }) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = stringResource(R.string.byok_reset_url),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    null
                },
                textStyle = AgentMeshMonoStyles.toolUri,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Next,
                ),
            )
        }

        AgentMeshOutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = stringResource(R.string.byok_api_key),
            placeholder = if (isEditing && editing.hasStoredKey) "••••••••••••••••" else stringResource(R.string.byok_paste_key),
            supportingText = when {
                isEditing && editing.hasStoredKey -> stringResource(R.string.byok_keep_key)
                preset == ByokPreset.CUSTOM -> stringResource(R.string.byok_key_optional)
                else -> null
            },
            visualTransformation = PasswordVisualTransformation(),
            textStyle = AgentMeshMonoStyles.toolUri,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Next,
            ),
        )

        if (preset == ByokPreset.CUSTOM || isEditing) {
            AgentMeshOutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = stringResource(R.string.field_display_name),
                placeholder = stringResource(R.string.byok_name_example),
                supportingText = stringResource(R.string.byok_name_hint),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
        }

        if (!showCustomUrlForPreset) {
            TextButton(
                onClick = { showCustomUrlForPreset = true },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
            ) {
                Text(stringResource(R.string.byok_use_custom_url), style = MaterialTheme.typography.labelMedium)
            }
        }

        if (!feedback.errorMessage.isNullOrBlank()) {
            Surface(
                shape = AgentMeshRadius.CodeBlockShape,
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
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

        if (revealFallback) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.byok_advanced_section),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val options = listOf(
                        null to stringResource(R.string.status_auto),
                        "OPENAI_COMPATIBLE" to "OpenAI",
                        "ANTHROPIC" to "Anthropic",
                    )
                    options.forEachIndexed { idx, (value, label) ->
                        SegmentedButton(
                            selected = forcedType == value,
                            onClick = { forcedType = value },
                            shape = SegmentedButtonDefaults.itemShape(idx, options.size),
                            label = { Text(label) },
                        )
                    }
                }
                AgentMeshOutlinedTextField(
                    value = customModelId,
                    onValueChange = { customModelId = it },
                    label = stringResource(R.string.byok_custom_model),
                    placeholder = stringResource(R.string.byok_custom_model_example, "claude-sonnet-4-5"),
                    supportingText = stringResource(R.string.byok_custom_model_hint),
                    textStyle = AgentMeshMonoStyles.toolUri,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = allowSelfSignedTls,
                            role = Role.Switch,
                            onValueChange = { allowSelfSignedTls = it },
                        ),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.byok_tls_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.byok_tls_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = allowSelfSignedTls,
                        onCheckedChange = null,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = forceHttp11,
                            role = Role.Switch,
                            onValueChange = { forceHttp11 = it },
                        ),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.byok_http11_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.byok_http11_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = forceHttp11,
                        onCheckedChange = null,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
        } else if (preset == ByokPreset.CUSTOM) {
            TextButton(
                onClick = { showAdvancedFallback = true },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
            ) {
                Text(stringResource(R.string.byok_advanced_toggle), style = MaterialTheme.typography.labelMedium)
            }
        }

        val canSubmit = !feedback.isBusy && (
            (preset == ByokPreset.CUSTOM && baseUrl.isNotBlank()) ||
                (preset != ByokPreset.CUSTOM && (apiKey.isNotBlank() || (isEditing && editing.hasStoredKey)))
            )

        Button(
            onClick = {
                onSubmit(
                    displayName,
                    baseUrl,
                    apiKey.takeIf { it.isNotBlank() },
                    forcedType,
                    customModelId.takeIf { it.isNotBlank() },
                    allowSelfSignedTls,
                    forceHttp11,
                )
            },
            enabled = canSubmit,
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
                Text(stringResource(R.string.byok_loading_models), style = MaterialTheme.typography.labelLarge)
            } else {
                Text(
                    text = stringResource(if (isEditing) R.string.byok_save_refresh else R.string.byok_connect),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }

    if (isEditing) {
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
            Text(stringResource(R.string.byok_remove), color = MaterialTheme.colorScheme.error)
        }
    }
}

private fun presetForProviderId(providerId: String): ByokPreset = when (providerId) {
    "openrouter" -> ByokPreset.OPENROUTER
    "anthropic" -> ByokPreset.ANTHROPIC
    "gemini" -> ByokPreset.GEMINI
    "openai" -> ByokPreset.OPENAI
    else -> ByokPreset.CUSTOM
}
