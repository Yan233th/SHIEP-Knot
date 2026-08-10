package io.github.yan233th.shiepknot.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Subject
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.model.ConnectionConfig
import io.github.yan233th.shiepknot.runtime.TunnelPhase
import io.github.yan233th.shiepknot.runtime.TunnelSnapshot
import io.github.yan233th.shiepknot.ui.log.AnsiLog
import kotlinx.coroutines.launch

enum class MainDestination {
    HOME,
    LOGS,
    SETTINGS,
}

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
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
    ) {
        NavigationBarItem(
            selected = destination == MainDestination.HOME,
            onClick = { onDestinationSelected(MainDestination.HOME) },
            icon = { Icon(Icons.Outlined.Home, contentDescription = null) },
            label = { Text(stringResource(R.string.nav_home)) },
        )
        NavigationBarItem(
            selected = destination == MainDestination.LOGS,
            onClick = { onDestinationSelected(MainDestination.LOGS) },
            icon = { Icon(Icons.AutoMirrored.Outlined.Subject, contentDescription = null) },
            label = { Text(stringResource(R.string.nav_logs)) },
        )
        NavigationBarItem(
            selected = destination == MainDestination.SETTINGS,
            onClick = { onDestinationSelected(MainDestination.SETTINGS) },
            icon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
            label = { Text(stringResource(R.string.nav_settings)) },
        )
    }
}

@Composable
private fun HomePage(
    snapshot: TunnelSnapshot,
    contentPadding: PaddingValues,
    onVpnToggle: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        ConnectionCard(snapshot = snapshot, onVpnToggle = onVpnToggle)
        ShortcutsSection()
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
    val shape = RoundedCornerShape(16.dp)

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = presentation.containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.9f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(presentation.indicatorBackground),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(presentation.indicatorColor),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.connection_status),
                        style = MaterialTheme.typography.labelMedium,
                        color = presentation.contentColor.copy(alpha = 0.62f),
                    )
                    Text(
                        text = stringResource(presentation.labelRes),
                        style = MaterialTheme.typography.titleLarge,
                        color = presentation.contentColor,
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.VpnKey,
                    contentDescription = null,
                    tint = presentation.contentColor.copy(alpha = 0.45f),
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = snapshot.detail.ifEmpty { stringResource(R.string.status_detail_stopped) },
                style = MaterialTheme.typography.bodyMedium,
                color = presentation.contentColor.copy(alpha = 0.72f),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Button(
                onClick = onVpnToggle,
                enabled = snapshot.phase != TunnelPhase.STOPPING,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (active) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    contentColor = if (active) {
                        MaterialTheme.colorScheme.onError
                    } else {
                        MaterialTheme.colorScheme.onPrimary
                    },
                ),
                elevation = ButtonDefaults.buttonElevation(
                    defaultElevation = 0.dp,
                    pressedElevation = 0.dp,
                ),
            ) {
                Text(
                    text = stringResource(if (active) R.string.action_stop else R.string.action_start),
                    style = MaterialTheme.typography.labelLarge,
                )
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
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.shortcut_placeholder),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.shortcut_placeholder_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LogsPage(
    logText: String,
    contentPadding: PaddingValues,
) {
    if (logText.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Subject,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = stringResource(R.string.logs_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.logs_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        return
    }

    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    var followBottom by remember { mutableStateOf(true) }
    var automaticScroll by remember { mutableStateOf(false) }
    val showReturnToBottom by remember {
        derivedStateOf { !followBottom && scrollState.maxValue > 0 }
    }
    val darkTheme = isSystemInDarkTheme()
    val panelColor = if (darkTheme) Color(0xFF151A18) else Color(0xFF17201D)
    val logColor = Color(0xFFD7E2DE)
    // Experiment: denser mono metrics (tighter line box + slight tracking).
    val logTextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = (-0.3).sp,
        color = logColor,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both,
        ),
    )
    val annotatedLog = remember(logText, logColor) {
        AnsiLog.toAnnotatedString(logText, defaultColor = logColor)
    }

    LaunchedEffect(scrollState) {
        snapshotFlow {
            Triple(
                scrollState.isScrollInProgress,
                scrollState.value >= scrollState.maxValue - 24,
                automaticScroll,
            )
        }.collect { (isScrolling, atBottom, isAutomatic) ->
            if (isScrolling && !isAutomatic) {
                followBottom = atBottom
            }
        }
    }
    LaunchedEffect(logText) {
        if (followBottom) {
            automaticScroll = true
            try {
                withFrameNanos { }
                scrollState.scrollTo(scrollState.maxValue)
            } finally {
                automaticScroll = false
            }
        }
    }

    Surface(
        color = panelColor,
        contentColor = logColor,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.logs_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = logColor,
                    )
                    Text(
                        text = stringResource(R.string.logs_raw_caption),
                        style = MaterialTheme.typography.labelSmall,
                        color = logColor.copy(alpha = 0.58f),
                    )
                }
                if (showReturnToBottom) {
                    TextButton(
                        onClick = {
                            followBottom = true
                            coroutineScope.launch {
                                automaticScroll = true
                                try {
                                    scrollState.animateScrollTo(scrollState.maxValue)
                                } finally {
                                    automaticScroll = false
                                }
                            }
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF8EDBC8)),
                    ) {
                        Text(stringResource(R.string.back_to_bottom))
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(logColor.copy(alpha = 0.12f)),
            )
            SelectionContainer {
                Text(
                    text = annotatedLog,
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    style = logTextStyle,
                )
            }
        }
    }
}

@Composable
private fun SettingsPage(
    initialConfig: ConnectionConfig,
    contentPadding: PaddingValues,
    onSave: (String, String, String) -> ConnectionConfig?,
) {
    var server by rememberSaveable { mutableStateOf(initialConfig.server) }
    var username by rememberSaveable { mutableStateOf(initialConfig.username) }
    var password by remember { mutableStateOf(initialConfig.password) }
    var passwordVisible by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_credentials_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.settings_credentials_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = server,
                    onValueChange = { server = it },
                    label = { Text(stringResource(R.string.server)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.username)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.password)) },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) {
                                    Icons.Outlined.VisibilityOff
                                } else {
                                    Icons.Outlined.Visibility
                                },
                                contentDescription = stringResource(
                                    if (passwordVisible) {
                                        R.string.hide_password
                                    } else {
                                        R.string.show_password
                                    },
                                ),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Button(
            onClick = {
                onSave(server, username, password)?.let { saved ->
                    server = saved.server
                    username = saved.username
                    password = saved.password
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Text(
                text = stringResource(R.string.save),
                style = MaterialTheme.typography.labelLarge,
            )
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.about_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(R.string.about_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            containerColor = colors.surfaceContainerLow,
            contentColor = colors.onSurface,
            indicatorBackground = colors.surfaceContainerHighest,
            indicatorColor = colors.outline,
        )
        TunnelPhase.STARTING, TunnelPhase.STOPPING -> StatusPresentation(
            labelRes = if (phase == TunnelPhase.STARTING) {
                R.string.status_starting
            } else {
                R.string.status_stopping
            },
            containerColor = colors.secondaryContainer,
            contentColor = colors.onSecondaryContainer,
            indicatorBackground = colors.secondary.copy(alpha = 0.16f),
            indicatorColor = colors.secondary,
        )
        TunnelPhase.RUNNING -> StatusPresentation(
            labelRes = R.string.status_running,
            containerColor = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
            indicatorBackground = colors.primary.copy(alpha = 0.16f),
            indicatorColor = colors.primary,
        )
        TunnelPhase.FAILED -> StatusPresentation(
            labelRes = R.string.status_failed,
            containerColor = colors.errorContainer,
            contentColor = colors.onErrorContainer,
            indicatorBackground = colors.error.copy(alpha = 0.16f),
            indicatorColor = colors.error,
        )
    }
}

private data class StatusPresentation(
    val labelRes: Int,
    val containerColor: Color,
    val contentColor: Color,
    val indicatorBackground: Color,
    val indicatorColor: Color,
)
