package io.github.yan233th.shiepknot.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.runtime.TunnelPhase
import io.github.yan233th.shiepknot.runtime.TunnelSnapshot

@Composable
fun HomePage(
    snapshot: TunnelSnapshot,
    contentPadding: PaddingValues,
    onVpnToggle: () -> Unit,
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
            ShortcutsSection()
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

    FramedPanel(
        borderColor = presentation.borderColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconWell(
                    fill = presentation.indicatorBackground,
                    border = presentation.indicatorBorder,
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(presentation.indicatorColor),
                    )
                }
                Spacer(Modifier.width(12.dp))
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
            if (active) {
                OutlinedButton(
                    onClick = onVpnToggle,
                    enabled = snapshot.phase != TunnelPhase.STOPPING,
                    shape = ShiepControlShape,
                    border = BorderStroke(ShiepDimens.stroke, colors.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(ShiepDimens.actionHeight),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = colors.error,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.action_stop),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            } else {
                Button(
                    onClick = onVpnToggle,
                    shape = ShiepControlShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(ShiepDimens.actionHeight),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                    elevation = ButtonDefaults.buttonElevation(
                        defaultElevation = 0.dp,
                        pressedElevation = 0.dp,
                    ),
                ) {
                    Text(
                        text = stringResource(R.string.action_start),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShortcutsSection() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.shortcuts_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.shortcuts_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    ShortcutPlaceholder(icon = Icons.Outlined.Apps)
                }
                Box(Modifier.weight(1f)) {
                    ShortcutPlaceholder(icon = Icons.Outlined.Link)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    ShortcutPlaceholder(icon = Icons.Outlined.Link)
                }
                Box(Modifier.weight(1f)) {
                    ShortcutPlaceholder(icon = Icons.Outlined.Apps)
                }
            }
        }
    }
}

@Composable
private fun ShortcutPlaceholder(icon: ImageVector) {
    val colors = MaterialTheme.colorScheme
    FramedPanel(
        modifier = Modifier
            .fillMaxWidth()
            .height(88.dp),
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
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.shortcut_placeholder),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.shortcut_placeholder_hint),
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
    return when (phase) {
        TunnelPhase.STOPPED -> StatusPresentation(
            labelRes = R.string.status_stopped,
            borderColor = colors.outlineVariant,
            indicatorBackground = colors.primaryContainer.copy(alpha = 0.45f),
            indicatorBorder = colors.primary.copy(alpha = 0.22f),
            indicatorColor = colors.outline,
        )
        TunnelPhase.STARTING, TunnelPhase.STOPPING -> StatusPresentation(
            labelRes = if (phase == TunnelPhase.STARTING) {
                R.string.status_starting
            } else {
                R.string.status_stopping
            },
            borderColor = colors.secondary.copy(alpha = 0.45f),
            indicatorBackground = colors.secondaryContainer,
            indicatorBorder = colors.secondary.copy(alpha = 0.40f),
            indicatorColor = colors.secondary,
        )
        TunnelPhase.RUNNING -> StatusPresentation(
            labelRes = R.string.status_running,
            borderColor = colors.primary.copy(alpha = 0.50f),
            indicatorBackground = colors.primaryContainer,
            indicatorBorder = colors.primary.copy(alpha = 0.45f),
            indicatorColor = colors.primary,
        )
        TunnelPhase.FAILED -> StatusPresentation(
            labelRes = R.string.status_failed,
            borderColor = colors.error.copy(alpha = 0.45f),
            indicatorBackground = colors.errorContainer,
            indicatorBorder = colors.error.copy(alpha = 0.40f),
            indicatorColor = colors.error,
        )
    }
}

private data class StatusPresentation(
    val labelRes: Int,
    val borderColor: Color,
    val indicatorBackground: Color,
    val indicatorBorder: Color,
    val indicatorColor: Color,
)
