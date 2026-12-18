package io.github.yan233th.shiepknot.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.runtime.TunnelPhase
import io.github.yan233th.shiepknot.runtime.TunnelSnapshot
import java.net.Proxy

/** Fixed traffic-light hues (not Material You) so status stays legible. */
private object TrafficLight {
    val green = Color(0xFF1F9D55)
    val amber = Color(0xFFE2A008)
    val red = Color(0xFFDE350B)
    /** Stopped: red lamp dimmed — "not go", distinct from hard failure. */
    val redDim = Color(0xFFDE350B).copy(alpha = 0.38f)
}

@Composable
fun HomePage(
    snapshot: TunnelSnapshot,
    contentPadding: PaddingValues,
    onVpnToggle: () -> Unit,
    campusProxy: () -> Proxy?,
    account: String,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
    ) {
        DestinationHeader(title = stringResource(R.string.home_title))
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            ConnectionCard(snapshot = snapshot, onVpnToggle = onVpnToggle)
            ShortcutsSection(campusProxy, account)
        }
    }
}

@Composable
private fun ConnectionCard(
    snapshot: TunnelSnapshot,
    onVpnToggle: () -> Unit,
) {
    val presentation = statusPresentation(snapshot.phase)
    val active = snapshot.phase == TunnelPhase.STARTING ||
        snapshot.phase == TunnelPhase.RUNNING ||
        snapshot.phase == TunnelPhase.STOPPING
    val colors = MaterialTheme.colorScheme
    val borderColor by animateColorAsState(
        targetValue = presentation.borderColor,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "status-border",
    )

    FramedPanel(
        borderColor = borderColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusTrafficLamp(phase = snapshot.phase)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.connection_status),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(presentation.labelRes),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface,
                    )
                }
                IconWell {
                    Icon(
                        imageVector = Icons.Outlined.VpnKey,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Text(
                text = snapshot.detail.ifEmpty { stringResource(R.string.status_detail_stopped) },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            // Start and Stop never show together — both solid filled actions.
            Button(
                onClick = onVpnToggle,
                enabled = snapshot.phase != TunnelPhase.STOPPING,
                shape = ShiepControlShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ShiepDimens.actionHeight),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (active) colors.error else colors.primary,
                    contentColor = if (active) colors.onError else colors.onPrimary,
                    disabledContainerColor = colors.error.copy(alpha = 0.45f),
                    disabledContentColor = colors.onError.copy(alpha = 0.80f),
                ),
                elevation = ButtonDefaults.buttonElevation(
                    defaultElevation = 0.dp,
                    pressedElevation = 0.dp,
                    disabledElevation = 0.dp,
                ),
            ) {
                Text(
                    text = stringResource(
                        if (active) R.string.action_stop else R.string.action_start,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

/**
 * Traffic-light status lamp: green / amber / red (dim red when stopped).
 * Circular housing so it reads as a lamp, not another square icon well.
 */
@Composable
private fun StatusTrafficLamp(phase: TunnelPhase) {
    val lamp = trafficLampColor(phase)
    val color by animateColorAsState(
        targetValue = lamp,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "status-lamp",
    )
    val glow by animateColorAsState(
        targetValue = lamp.copy(alpha = if (phase == TunnelPhase.STOPPED) 0.10f else 0.18f),
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "status-lamp-glow",
    )
    val ring by animateColorAsState(
        targetValue = lamp.copy(alpha = if (phase == TunnelPhase.STOPPED) 0.28f else 0.50f),
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "status-lamp-ring",
    )
    Box(
        modifier = Modifier
            .size(ShiepDimens.iconWellSize)
            .clip(CircleShape)
            .background(glow)
            .border(BorderStroke(ShiepDimens.stroke, ring), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(color),
        )
    }
}

private fun trafficLampColor(phase: TunnelPhase): Color = when (phase) {
    TunnelPhase.RUNNING -> TrafficLight.green
    TunnelPhase.STARTING, TunnelPhase.STOPPING -> TrafficLight.amber
    TunnelPhase.FAILED -> TrafficLight.red
    TunnelPhase.STOPPED -> TrafficLight.redDim
}

@Composable
private fun ShortcutsSection(campusProxy: () -> Proxy?, account: String) {
    val context = LocalContext.current
    val payment = CampusShortcuts.paymentCode
    fun open(shortcut: CampusShortcut) = CampusShortcuts.open(context, shortcut, campusProxy(), account)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.shortcuts_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { open(payment) },
                enabled = campusProxy() != null,
                shape = ShiepControlShape,
            ) {
                Icon(payment.icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(payment.titleRes))
            }
        }
        Text(
            text = stringResource(R.string.shortcuts_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CampusShortcuts.grid.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { shortcut ->
                        Box(modifier = Modifier.weight(1f)) {
                            ShortcutCard(
                                shortcut = shortcut,
                                enabled = shortcut.site == null || campusProxy() != null,
                                onClick = { open(shortcut) },
                            )
                        }
                    }
                    if (row.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutCard(
    shortcut: CampusShortcut,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    FramedPanel(
        modifier = Modifier
            .fillMaxWidth()
            .height(88.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            IconWell(
                size = ShiepDimens.shortcutWellSize,
                radius = ShiepDimens.wellRadiusSmall,
                border = colors.primary.copy(alpha = 0.22f),
            ) {
                Icon(
                    imageVector = shortcut.icon,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(shortcut.titleRes),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(shortcut.hintRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun statusPresentation(phase: TunnelPhase): StatusPresentation {
    val colors = MaterialTheme.colorScheme
    val lamp = trafficLampColor(phase)
    return when (phase) {
        TunnelPhase.STOPPED -> StatusPresentation(
            labelRes = R.string.status_stopped,
            borderColor = colors.outlineVariant,
        )
        TunnelPhase.STARTING, TunnelPhase.STOPPING -> StatusPresentation(
            labelRes = if (phase == TunnelPhase.STARTING) {
                R.string.status_starting
            } else {
                R.string.status_stopping
            },
            borderColor = lamp.copy(alpha = 0.55f),
        )
        TunnelPhase.RUNNING -> StatusPresentation(
            labelRes = R.string.status_running,
            borderColor = lamp.copy(alpha = 0.50f),
        )
        TunnelPhase.FAILED -> StatusPresentation(
            labelRes = R.string.status_failed,
            borderColor = lamp.copy(alpha = 0.55f),
        )
    }
}

private data class StatusPresentation(
    val labelRes: Int,
    val borderColor: Color,
)
