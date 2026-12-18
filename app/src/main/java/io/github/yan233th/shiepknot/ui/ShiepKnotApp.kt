package io.github.yan233th.shiepknot.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Subject
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.model.ConnectionConfig
import io.github.yan233th.shiepknot.runtime.TunnelSnapshot
import io.github.yan233th.shiepknot.ui.theme.LogPanelColors
import java.net.Proxy
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** Shared by page content and bottom-bar chrome (one transition, one clock). */
private const val DestinationAnimMs = 280
private val DestinationEasing = FastOutSlowInEasing

enum class MainDestination {
    HOME,
    SCHEDULE,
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
    NavItem(MainDestination.SCHEDULE, Icons.Outlined.DateRange, R.string.nav_schedule),
    NavItem(MainDestination.LOGS, Icons.AutoMirrored.Outlined.Subject, R.string.nav_logs),
    NavItem(MainDestination.SETTINGS, Icons.Outlined.Settings, R.string.nav_settings),
)

@Composable
internal fun ShiepKnotApp(
    destination: MainDestination,
    snapshot: TunnelSnapshot,
    logs: Flow<String>,
    readProfile: () -> ConnectionConfig,
    readPassword: (String) -> String,
    onDestinationSelected: (MainDestination) -> Unit,
    onVpnToggle: () -> Unit,
    schedule: () -> ScheduleViewModel,
    onSync: (LocalDate) -> Unit,
    onSaveSettings: (String, String, String?) -> ConnectionConfig?,
    campusProxy: () -> Proxy?,
) {
    val colors = MaterialTheme.colorScheme
    val terminalBg = LogPanelColors.background(isSystemInDarkTheme())
    var scheduleDate by rememberSaveable { mutableStateOf<Long?>(null) }

    // One transition drives page content and nav chrome so they cannot drift.
    val transition = updateTransition(targetState = destination, label = "main-destination")
    val colorSpec = tween<Color>(DestinationAnimMs, easing = DestinationEasing)

    val barColor by transition.animateColor(transitionSpec = { colorSpec }, label = "nav-bar") { dest ->
        if (dest == MainDestination.LOGS) terminalBg else colors.surfaceContainerLowest
    }
    val hairline by transition.animateColor(transitionSpec = { colorSpec }, label = "nav-hairline") { dest ->
        if (dest == MainDestination.LOGS) {
            LogPanelColors.text.copy(alpha = 0.12f)
        } else {
            colors.outlineVariant
        }
    }
    val selected by transition.animateColor(transitionSpec = { colorSpec }, label = "nav-selected") { dest ->
        if (dest == MainDestination.LOGS) LogPanelColors.accent else colors.primary
    }
    val unselected by transition.animateColor(transitionSpec = { colorSpec }, label = "nav-unselected") { dest ->
        if (dest == MainDestination.LOGS) {
            LogPanelColors.text.copy(alpha = 0.55f)
        } else {
            colors.onSurfaceVariant
        }
    }
    val indicator by transition.animateColor(transitionSpec = { colorSpec }, label = "nav-indicator") { dest ->
        val base = if (dest == MainDestination.LOGS) LogPanelColors.accent else colors.primary
        base.copy(alpha = if (dest == MainDestination.LOGS) 0.14f else 0.12f)
    }
    val contentColor by transition.animateColor(transitionSpec = { colorSpec }, label = "nav-content") { dest ->
        if (dest == MainDestination.LOGS) LogPanelColors.text else colors.onSurfaceVariant
    }

    Scaffold(
        containerColor = colors.background,
        bottomBar = {
            AppNavigationBar(
                destination = destination,
                barColor = barColor,
                hairline = hairline,
                selected = selected,
                unselected = unselected,
                indicator = indicator,
                contentColor = contentColor,
                onDestinationSelected = onDestinationSelected,
            )
        },
    ) { innerPadding ->
        transition.AnimatedContent(
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                val enterX: (Int) -> Int = { width ->
                    if (forward) width / 10 else -width / 10
                }
                val exitX: (Int) -> Int = { width ->
                    if (forward) -width / 10 else width / 10
                }
                val fade = tween<Float>(DestinationAnimMs, easing = DestinationEasing)
                val slide = tween<IntOffset>(DestinationAnimMs, easing = DestinationEasing)
                (
                    fadeIn(fade) + slideInHorizontally(slide, enterX)
                    ).togetherWith(
                    fadeOut(fade) + slideOutHorizontally(slide, exitX),
                )
            },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            when (page) {
                MainDestination.HOME -> HomePage(
                    snapshot = snapshot,
                    contentPadding = innerPadding,
                    onVpnToggle = onVpnToggle,
                    campusProxy = campusProxy,
                )
                MainDestination.SCHEDULE -> SchedulePage(
                    padding = innerPadding,
                    selectedEpochDay = scheduleDate,
                    username = remember { readProfile().username },
                    schedule = schedule(),
                    canSync = snapshot.campusProxy != null,
                    onSync = onSync,
                    onDate = { scheduleDate = it },
                )
                MainDestination.LOGS -> LogsPage(
                    logs = logs,
                    contentPadding = innerPadding,
                )
                MainDestination.SETTINGS -> SettingsPage(
                    initialConfig = remember { readProfile() },
                    readPassword = readPassword,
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
    barColor: Color,
    hairline: Color,
    selected: Color,
    unselected: Color,
    indicator: Color,
    contentColor: Color,
    onDestinationSelected: (MainDestination) -> Unit,
) {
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
            modifier = Modifier
                .background(barColor)
                .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                .height(68.dp),
            windowInsets = WindowInsets(0, 0, 0, 0),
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
