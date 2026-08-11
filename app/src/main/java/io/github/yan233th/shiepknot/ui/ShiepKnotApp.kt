package io.github.yan233th.shiepknot.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Subject
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.model.ConnectionConfig
import io.github.yan233th.shiepknot.runtime.TunnelSnapshot
import io.github.yan233th.shiepknot.ui.theme.LogPanelColors

/** Match page slide/fade so shell chrome does not snap ahead of content. */
private const val DestinationAnimMs = 240

enum class MainDestination {
    HOME,
    LOGS,
    SETTINGS,
}

private data class NavItem(
    val destination: MainDestination,
    val icon: ImageVector,
    val labelRes: Int,
)

private val NavItems = listOf(
    NavItem(MainDestination.HOME, Icons.Outlined.Home, R.string.nav_home),
    NavItem(MainDestination.LOGS, Icons.AutoMirrored.Outlined.Subject, R.string.nav_logs),
    NavItem(MainDestination.SETTINGS, Icons.Outlined.Settings, R.string.nav_settings),
)

@Composable
fun ShiepKnotApp(
    destination: MainDestination,
    snapshot: TunnelSnapshot,
    initialConfig: ConnectionConfig,
    onDestinationSelected: (MainDestination) -> Unit,
    onVpnToggle: () -> Unit,
    onSaveSettings: (String, String, String) -> ConnectionConfig?,
) {
    val logsMode = destination == MainDestination.LOGS
    val terminalBg = LogPanelColors.background(isSystemInDarkTheme())

    // Top app bar is page-local (Home/Settings), not shell-level. Toggling a
    // shared Scaffold topBar on Logs was collapsing contentPadding and jumping
    // the outgoing page upward mid-transition.
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            AppNavigationBar(
                destination = destination,
                terminalMode = logsMode,
                terminalBackground = terminalBg,
                onDestinationSelected = onDestinationSelected,
            )
        },
    ) { innerPadding ->
        AnimatedContent(
            targetState = destination,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                val enterX: (Int) -> Int = { width ->
                    if (forward) width / 10 else -width / 10
                }
                val exitX: (Int) -> Int = { width ->
                    if (forward) -width / 10 else width / 10
                }
                (
                    fadeIn(tween(DestinationAnimMs)) +
                        slideInHorizontally(tween(DestinationAnimMs), enterX)
                    ).togetherWith(
                    fadeOut(tween(DestinationAnimMs * 2 / 3)) +
                        slideOutHorizontally(tween(DestinationAnimMs), exitX),
                )
            },
            label = "main-destination",
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            when (page) {
                MainDestination.HOME -> HomePage(
                    snapshot = snapshot,
                    contentPadding = innerPadding,
                    onVpnToggle = onVpnToggle,
                )
                MainDestination.LOGS -> LogsPage(
                    logText = snapshot.logText,
                    contentPadding = innerPadding,
                )
                MainDestination.SETTINGS -> SettingsPage(
                    initialConfig = initialConfig,
                    contentPadding = innerPadding,
                    onSave = onSaveSettings,
                )
            }
        }
    }
}

@Composable
private fun AppNavigationBar(
    destination: MainDestination,
    terminalMode: Boolean,
    terminalBackground: Color,
    onDestinationSelected: (MainDestination) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val anim = tween<Color>(DestinationAnimMs)
    // Crossfade with the page transition instead of snapping on destination change.
    val barColor by animateColorAsState(
        targetValue = if (terminalMode) terminalBackground else colors.surfaceContainerLowest,
        animationSpec = anim,
        label = "nav-bar-color",
    )
    val hairline by animateColorAsState(
        targetValue = if (terminalMode) {
            LogPanelColors.text.copy(alpha = 0.12f)
        } else {
            colors.outlineVariant
        },
        animationSpec = anim,
        label = "nav-hairline",
    )
    val selected by animateColorAsState(
        targetValue = if (terminalMode) LogPanelColors.accent else colors.primary,
        animationSpec = anim,
        label = "nav-selected",
    )
    val unselected by animateColorAsState(
        targetValue = if (terminalMode) {
            LogPanelColors.text.copy(alpha = 0.55f)
        } else {
            colors.onSurfaceVariant
        },
        animationSpec = anim,
        label = "nav-unselected",
    )
    val indicator by animateColorAsState(
        targetValue = selected.copy(alpha = if (terminalMode) 0.14f else 0.12f),
        animationSpec = anim,
        label = "nav-indicator",
    )
    val contentColor by animateColorAsState(
        targetValue = if (terminalMode) LogPanelColors.text else colors.onSurfaceVariant,
        animationSpec = anim,
        label = "nav-content",
    )
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = selected,
        selectedTextColor = selected,
        indicatorColor = indicator,
        unselectedIconColor = unselected,
        unselectedTextColor = unselected,
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(ShiepDimens.stroke)
                .background(hairline),
        )
        NavigationBar(
            containerColor = barColor,
            contentColor = contentColor,
            tonalElevation = 0.dp,
        ) {
            NavItems.forEach { item ->
                NavigationBarItem(
                    selected = destination == item.destination,
                    onClick = { onDestinationSelected(item.destination) },
                    icon = { Icon(item.icon, contentDescription = null) },
                    label = { Text(stringResource(item.labelRes)) },
                    colors = itemColors,
                )
            }
        }
    }
}
