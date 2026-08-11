package io.github.yan233th.shiepknot.ui

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.model.ConnectionConfig
import io.github.yan233th.shiepknot.runtime.TunnelSnapshot
import io.github.yan233th.shiepknot.ui.theme.LogPanelColors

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

@OptIn(ExperimentalMaterial3Api::class)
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
    val title = stringResource(
        when (destination) {
            MainDestination.HOME -> R.string.home_title
            MainDestination.LOGS -> R.string.logs_title
            MainDestination.SETTINGS -> R.string.settings_title
        },
    )

    Scaffold(
        // Logs is a full-bleed terminal surface; other tabs keep app paper.
        containerColor = if (logsMode) terminalBg else MaterialTheme.colorScheme.background,
        topBar = {
            if (!logsMode) {
                LargeTopAppBar(
                    title = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                )
            }
        },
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
                    fadeIn(tween(200)) + slideInHorizontally(tween(240), enterX)
                    ).togetherWith(
                    fadeOut(tween(140)) + slideOutHorizontally(tween(240), exitX),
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
    // On Logs, sink the bar into the terminal strip so the page reads as one surface.
    val barColor = if (terminalMode) terminalBackground else colors.surfaceContainerLowest
    val hairline = if (terminalMode) {
        LogPanelColors.text.copy(alpha = 0.12f)
    } else {
        colors.outlineVariant
    }
    val itemColors = if (terminalMode) {
        NavigationBarItemDefaults.colors(
            selectedIconColor = LogPanelColors.accent,
            selectedTextColor = LogPanelColors.accent,
            indicatorColor = LogPanelColors.accent.copy(alpha = 0.14f),
            unselectedIconColor = LogPanelColors.text.copy(alpha = 0.55f),
            unselectedTextColor = LogPanelColors.text.copy(alpha = 0.55f),
        )
    } else {
        NavigationBarItemDefaults.colors(
            selectedIconColor = colors.primary,
            selectedTextColor = colors.primary,
            indicatorColor = colors.primary.copy(alpha = 0.12f),
            unselectedIconColor = colors.onSurfaceVariant,
            unselectedTextColor = colors.onSurfaceVariant,
        )
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(ShiepDimens.stroke)
                .background(hairline),
        )
        NavigationBar(
            containerColor = barColor,
            contentColor = if (terminalMode) LogPanelColors.text else colors.onSurfaceVariant,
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
