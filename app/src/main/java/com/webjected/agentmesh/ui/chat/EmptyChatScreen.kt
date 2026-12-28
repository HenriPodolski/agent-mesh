package com.webjected.agentmesh.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.local.llm.RamCompatibility
import com.webjected.agentmesh.ui.components.AgentMeshLogo
import com.webjected.agentmesh.ui.components.RamCompatibilityBadge
import com.webjected.agentmesh.ui.components.TightRamWarningDialog
import com.webjected.agentmesh.ui.model.ModelOptionUi
import com.webjected.agentmesh.ui.model.StarterPromptUi
import com.webjected.agentmesh.ui.theme.AgentMeshRadius
import kotlin.math.roundToInt

@Composable
fun EmptyChatScreen(
    starterPrompts: List<StarterPromptUi>,
    isIncognito: Boolean,
    onStarterClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    hasAvailableModel: Boolean = true,
    onboardingLocalModel: ModelOptionUi? = null,
    availableRamGb: Float = 0f,
    totalRamGb: Float = 0f,
    onStartOpenRouterSignIn: () -> Unit = {},
    onDownloadLocalModel: (String) -> Unit = {},
    onCancelLocalModelDownload: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    var pendingTightRamModel by remember { mutableStateOf<ModelOptionUi?>(null) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 24.dp),
    ) {
        AgentMeshLogo(
            size = 64.dp,
            breathe = true,
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = stringResource(R.string.empty_tagline),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 300.dp),
        )

        if (isIncognito) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = AgentMeshRadius.PillShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(AgentMeshRadius.HairlineWidth, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.empty_incognito_badge),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        if (hasAvailableModel) {
            StarterPromptsList(
                starterPrompts = starterPrompts,
                onStarterClick = onStarterClick,
            )
        } else {
            NoModelOnboardingChoices(
                localModel = onboardingLocalModel,
                onStartOpenRouterSignIn = onStartOpenRouterSignIn,
                onDownloadLocalModel = { model ->
                    when (model.ramCompatibility) {
                        RamCompatibility.TIGHT -> pendingTightRamModel = model
                        RamCompatibility.INSUFFICIENT -> Unit
                        else -> onDownloadLocalModel(model.id)
                    }
                },
                onCancelLocalModelDownload = onCancelLocalModelDownload,
                onOpenSettings = onOpenSettings,
            )
        }
    }

    val confirmModel = pendingTightRamModel
    if (confirmModel != null) {
        TightRamWarningDialog(
            model = confirmModel,
            isDownload = true,
            availableRamGb = availableRamGb,
            totalRamGb = totalRamGb,
            onConfirm = {
                pendingTightRamModel = null
                onDownloadLocalModel(confirmModel.id)
            },
            onDismiss = { pendingTightRamModel = null },
        )
    }
}

@Composable
private fun StarterPromptsList(
    starterPrompts: List<StarterPromptUi>,
    onStarterClick: (String) -> Unit,
) {
    val localizedStarters = listOf(
        StarterPromptUi(
            label = stringResource(R.string.starter_github_label),
            prompt = stringResource(R.string.starter_github_prompt),
        ),
        StarterPromptUi(
            label = stringResource(R.string.starter_briefing_label),
            prompt = stringResource(R.string.starter_briefing_prompt),
        ),
        StarterPromptUi(
            label = stringResource(R.string.starter_local_label),
            prompt = stringResource(R.string.starter_local_prompt),
        ),
    )
    val displayStarters = if (starterPrompts.isEmpty() || starterPrompts == com.webjected.agentmesh.ui.model.MockSeedData.starterPrompts) {
        localizedStarters
    } else {
        starterPrompts
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 380.dp),
    ) {
        displayStarters.forEach { starter ->
            Surface(
                onClick = { onStarterClick(starter.prompt) },
                shape = AgentMeshRadius.StarterCardShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = AgentMeshRadius.HairlineWidth,
                    color = MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Text(
                        text = starter.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun NoModelOnboardingChoices(
    localModel: ModelOptionUi?,
    onStartOpenRouterSignIn: () -> Unit,
    onDownloadLocalModel: (ModelOptionUi) -> Unit,
    onCancelLocalModelDownload: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp),
    ) {
        Text(
            text = stringResource(R.string.empty_setup_heading),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp)
                .semantics { heading() },
        )

        // 1. Open Settings to connect any BYOK provider / custom server / local import
        OnboardingOptionCard(
            icon = Icons.Rounded.Settings,
            title = stringResource(R.string.empty_setup_settings_title),
            subtitle = stringResource(R.string.empty_setup_settings_sub),
            emphasized = true,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onOpenSettings()
            },
        )

        // 2. Direct 1-Tap OpenRouter sign-in (matches Settings flow)
        OnboardingOptionCard(
            icon = Icons.AutoMirrored.Rounded.Login,
            title = stringResource(R.string.empty_setup_openrouter_title),
            subtitle = stringResource(R.string.empty_setup_openrouter_sub),
            emphasized = false,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onStartOpenRouterSignIn()
            },
        )

        // 3. Direct ungated On-Device Local Model download (always available without HF token)
        LocalDownloadOnboardingCard(
            model = localModel,
            onDownload = { model ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onDownloadLocalModel(model)
            },
            onCancel = onCancelLocalModelDownload,
            onFallbackOpenSettings = onOpenSettings,
        )
    }
}

@Composable
private fun OnboardingOptionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    emphasized: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = AgentMeshRadius.StarterCardShape,
        color = if (emphasized) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (emphasized) 1.dp else AgentMeshRadius.HairlineWidth,
            color = if (emphasized) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = if (emphasized) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (emphasized) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f),
            ) {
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

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalDownloadOnboardingCard(
    model: ModelOptionUi?,
    onDownload: (ModelOptionUi) -> Unit,
    onCancel: (String) -> Unit,
    onFallbackOpenSettings: () -> Unit,
) {
    val isDownloading = model?.isDownloading == true
    val isInsufficientRam = model?.ramCompatibility == RamCompatibility.INSUFFICIENT
    val isClickable = !isDownloading && !isInsufficientRam

    Surface(
        onClick = {
            if (model != null && isClickable) {
                onDownload(model)
            } else if (model == null) {
                onFallbackOpenSettings()
            }
        },
        enabled = isClickable,
        shape = AgentMeshRadius.StarterCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (isDownloading) 1.dp else AgentMeshRadius.HairlineWidth,
            color = if (isDownloading) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .alpha(if (isInsufficientRam) 0.72f else 1f),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = when {
                                model != null && isDownloading -> stringResource(
                                    R.string.empty_setup_local_downloading,
                                    model.shortName,
                                    (model.downloadProgress * 100).roundToInt(),
                                )
                                model != null -> stringResource(R.string.empty_setup_local_title, model.shortName)
                                else -> stringResource(R.string.empty_setup_local_title_fallback)
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (model != null && !isDownloading) {
                            model.ramCompatibility?.let { RamCompatibilityBadge(it) }
                        }
                    }

                    Text(
                        text = when {
                            isInsufficientRam -> stringResource(R.string.local_models_insufficient_ram_blocked)
                            model != null && !model.sizeLabel.isNullOrBlank() && !model.ramLabel.isNullOrBlank() ->
                                stringResource(R.string.empty_setup_local_sub, model.sizeLabel, model.ramLabel)
                            else -> stringResource(R.string.empty_setup_local_sub_fallback)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isInsufficientRam) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                if (isDownloading && model != null) {
                    IconButton(onClick = { onCancel(model.id) }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_cancel),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else if (!isInsufficientRam) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (isDownloading && model != null) {
                LinearProgressIndicator(
                    progress = { model.downloadProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(AgentMeshRadius.PillShape),
                )
            }

            val err = model?.downloadError
            if (!err.isNullOrBlank() && !isDownloading) {
                Surface(
                    shape = AgentMeshRadius.BadgeShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}
