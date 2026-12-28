package com.webjected.agentmesh.ui.browser

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.browser.BrowserControlMode
import com.webjected.agentmesh.data.browser.BrowserSessionState
import com.webjected.agentmesh.data.browser.DeviceBrowserController
import com.webjected.agentmesh.data.browser.DomainApprovalDecision
import com.webjected.agentmesh.data.browser.PendingDomainApproval
import com.webjected.agentmesh.ui.theme.AgentMeshMonoStyles
import com.webjected.agentmesh.ui.theme.AgentMeshRadius
import com.webjected.agentmesh.ui.theme.AgentMeshTheme

/**
 * Compact light-blue (`primaryContainer`) live status pill anchored above the chat composer
 * whenever `mcp://device.browser` is active. Tapping opens the visible live WebView sheet.
 */
@Composable
fun AgentBrowsingPill(
    state: BrowserSessionState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val needsAction = state.controlMode == BrowserControlMode.NEEDS_USER_ACTION
    val isTakeover = state.controlMode == BrowserControlMode.USER_TAKEOVER
    val containerColor = when {
        needsAction -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = when {
        needsAction -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    val domainText = state.currentDomain.ifBlank { stringResource(R.string.mcp_builtin_browser) }
    val label = when {
        needsAction -> stringResource(R.string.browser_pill_action_needed, domainText)
        isTakeover -> stringResource(R.string.browser_pill_takeover, domainText)
        else -> stringResource(R.string.browser_pill_browsing, domainText)
    }

    Surface(
        onClick = onClick,
        shape = AgentMeshRadius.PillShape,
        color = containerColor,
        border = BorderStroke(
            AgentMeshRadius.HairlineWidth,
            contentColor.copy(alpha = 0.22f),
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
        ) {
            Icon(
                imageVector = when {
                    needsAction -> Icons.Rounded.Warning
                    isTakeover -> Icons.Rounded.PanTool
                    else -> Icons.Rounded.Language
                },
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = AgentMeshRadius.BadgeShape,
                color = contentColor.copy(alpha = 0.12f),
            ) {
                Text(
                    text = "${state.stepCountThisTurn}/${state.maxStepsThisTurn}",
                    style = AgentMeshMonoStyles.badge,
                    color = contentColor,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
            Text(
                text = stringResource(if (needsAction) R.string.browser_take_over else R.string.action_view),
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
            )
        }
    }
}

/**
 * Inline per-domain navigation approval prompt shown before the agent navigates to any
 * unapproved HTTPS origin (`Allow Once` / `Allow for Session` / `Deny`).
 */
@Composable
fun BrowserDomainApprovalCard(
    approval: PendingDomainApproval,
    onDecision: (requestId: String, decision: DomainApprovalDecision) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = AgentMeshRadius.TaskCardShape,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
        border = BorderStroke(
            AgentMeshRadius.HairlineWidth,
            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.browser_domain_approval_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Surface(
                shape = AgentMeshRadius.CodeBlockShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(
                    AgentMeshRadius.HairlineWidth,
                    MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Text(
                        text = approval.origin,
                        style = AgentMeshMonoStyles.toolUri,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (approval.url != approval.origin) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = approval.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = { onDecision(approval.requestId, DomainApprovalDecision.ALLOW_ONCE) },
                    shape = AgentMeshRadius.PillShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(stringResource(R.string.browser_allow_once), style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = { onDecision(approval.requestId, DomainApprovalDecision.ALLOW_SESSION) },
                    shape = AgentMeshRadius.PillShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(stringResource(R.string.browser_allow_session), style = MaterialTheme.typography.labelMedium)
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(
                    onClick = { onDecision(approval.requestId, DomainApprovalDecision.DENY) },
                ) {
                    Text(
                        text = stringResource(R.string.action_deny),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

/**
 * Full-height visible [ModalBottomSheet] hosting the on-demand hardened [android.webkit.WebView]
 * for `mcp://device.browser`, with read-only URL bar, back/reload controls, Take Over / Resume Agent,
 * and Stop & Close.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceBrowserSheet(
    state: BrowserSessionState,
    browserController: DeviceBrowserController,
    onTakeOver: () -> Unit,
    onResumeAgent: () -> Unit,
    onStopAndClose: () -> Unit,
    onHideSheet: () -> Unit,
    onResolveDomainApproval: (requestId: String, decision: DomainApprovalDecision) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    var lastBackPressMs by remember { mutableLongStateOf(0L) }

    // Guard against rapid back presses: navigate WebView history first, else collapse sheet cleanly
    BackHandler(enabled = true) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBackPressMs < 350L) return@BackHandler
        lastBackPressMs = now
        if (!browserController.navigateBackInSheet()) {
            onHideSheet()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onHideSheet,
        sheetState = sheetState,
        dragHandle = null,
        shape = AgentMeshRadius.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxHeight(0.94f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // Top Chrome Bar: Back, Reload, Read-only URL pill, Collapse
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            ) {
                IconButton(
                    onClick = { browserController.navigateBackInSheet() },
                    enabled = state.canGoBack,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        modifier = Modifier.size(20.dp),
                    )
                }

                IconButton(
                    onClick = { browserController.reloadInSheet() },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.action_refresh),
                        modifier = Modifier.size(20.dp),
                    )
                }

                Surface(
                    shape = AgentMeshRadius.PillShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        AgentMeshRadius.HairlineWidth,
                        MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = stringResource(R.string.browser_cd_secure_connection),
                            tint = AgentMeshTheme.extendedColors.success,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = state.currentUrl.removePrefix("https://").ifBlank {
                                stringResource(R.string.mcp_builtin_browser)
                            },
                            style = AgentMeshMonoStyles.toolUri,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${state.stepCountThisTurn}/${state.maxStepsThisTurn}",
                            style = AgentMeshMonoStyles.badge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                IconButton(
                    onClick = onHideSheet,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.browser_cd_minimize),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            if (state.isLoading) {
                LinearProgressIndicator(
                    progress = { (state.loadProgress.coerceIn(5, 100)) / 100f },
                    color = AgentMeshTheme.extendedColors.glacierAccent,
                    trackColor = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                )
            } else {
                HorizontalDivider(
                    thickness = AgentMeshRadius.HairlineWidth,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }

            // Status / Guardrail banner when action is needed or user took over
            val bannerText = when {
                state.controlMode == BrowserControlMode.NEEDS_USER_ACTION ->
                    state.statusDetail ?: stringResource(R.string.browser_banner_needs_action)
                state.controlMode == BrowserControlMode.USER_TAKEOVER ->
                    stringResource(R.string.browser_banner_takeover)
                !state.statusDetail.isNullOrBlank() -> state.statusDetail
                else -> null
            }
            AnimatedVisibility(visible = bannerText != null) {
                if (bannerText != null) {
                    val isAlert = state.controlMode == BrowserControlMode.NEEDS_USER_ACTION
                    val bg = if (isAlert) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
                    val fg = if (isAlert) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bg)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(fg),
                        )
                        Text(
                            text = bannerText,
                            style = MaterialTheme.typography.bodySmall,
                            color = fg,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Show inline per-domain approval inside the sheet if triggered while sheet is open
            state.pendingDomainApproval?.let { pending ->
                BrowserDomainApprovalCard(
                    approval = pending,
                    onDecision = onResolveDomainApproval,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }

            // Live WebView Surface (dark background matches theme so dark mode never flashes white)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                AndroidView(
                    factory = { ctx ->
                        browserController.obtainWebViewForSheet(ctx, isDarkTheme)
                    },
                    onRelease = { wv ->
                        browserController.detachWebViewFromSheet(wv)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            HorizontalDivider(
                thickness = AgentMeshRadius.HairlineWidth,
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            // Bottom Control Bar: Take Over / Resume Agent + Stop & Close
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                if (state.controlMode == BrowserControlMode.USER_TAKEOVER) {
                    Button(
                        onClick = onResumeAgent,
                        shape = AgentMeshRadius.PillShape,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.browser_resume_agent), style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    Button(
                        onClick = onTakeOver,
                        shape = AgentMeshRadius.PillShape,
                        colors = if (state.controlMode == BrowserControlMode.NEEDS_USER_ACTION) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PanTool,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.browser_take_over), style = MaterialTheme.typography.labelLarge)
                    }
                }

                OutlinedButton(
                    onClick = onStopAndClose,
                    shape = AgentMeshRadius.PillShape,
                    border = BorderStroke(
                        AgentMeshRadius.HairlineWidth,
                        MaterialTheme.colorScheme.error.copy(alpha = 0.5f),
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.browser_stop_and_close),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}
