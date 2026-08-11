package io.github.yan233th.shiepknot.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.model.ConnectionConfig
import io.github.yan233th.shiepknot.runtime.TunnelSnapshot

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
    val title = stringResource(
        when (destination) {
            MainDestination.HOME -> R.string.home_title
            MainDestination.LOGS -> R.string.logs_title
            MainDestination.SETTINGS -> R.string.settings_title
        },
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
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
        },
        bottomBar = {
            AppNavigationBar(
                destination = destination,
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
    onDestinationSelected: (MainDestination) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = colors.primary,
        selectedTextColor = colors.primary,
        indicatorColor = colors.primary.copy(alpha = 0.12f),
        unselectedIconColor = colors.onSurfaceVariant,
        unselectedTextColor = colors.onSurfaceVariant,
    )
    // Own framed strip: top hairline + solid paper surface vs page background.
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(ShiepDimens.stroke)
                .background(colors.outlineVariant),
        )
        NavigationBar(
            containerColor = colors.surfaceContainerLowest,
            contentColor = colors.onSurfaceVariant,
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
