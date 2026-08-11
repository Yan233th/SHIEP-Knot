package io.github.yan233th.shiepknot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Subject
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.ui.log.AnsiLog
import io.github.yan233th.shiepknot.ui.theme.LogPanelColors
import io.github.yan233th.shiepknot.ui.theme.logMonoTextStyle
import kotlinx.coroutines.launch

@Composable
fun LogsPage(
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
            FramedPanel(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    IconWell {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Subject,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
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
    val panelColor = LogPanelColors.background(darkTheme)
    val logColor = LogPanelColors.text
    val logTextStyle = logMonoTextStyle(logColor)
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

    FramedPanel(
        color = panelColor,
        contentColor = logColor,
        borderColor = LogPanelColors.border,
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 12.dp),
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
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = LogPanelColors.accent,
                        ),
                    ) {
                        Text(stringResource(R.string.back_to_bottom))
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ShiepDimens.stroke)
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
