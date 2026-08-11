package io.github.yan233th.shiepknot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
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

/**
 * Full-bleed terminal-like session output. This destination is only logs —
 * no page title chrome, no framed card; bottom nav is provided by the shell.
 */
@Composable
fun LogsPage(
    logText: String,
    contentPadding: PaddingValues,
) {
    val darkTheme = isSystemInDarkTheme()
    val panelColor = LogPanelColors.background(darkTheme)
    val logColor = LogPanelColors.text
    val logTextStyle = logMonoTextStyle(logColor)
    val empty = logText.isEmpty()

    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    var followBottom by remember { mutableStateOf(true) }
    var automaticScroll by remember { mutableStateOf(false) }
    val showReturnToBottom by remember {
        derivedStateOf { !empty && !followBottom && scrollState.maxValue > 0 }
    }
    val annotatedLog = remember(logText, logColor) {
        if (logText.isEmpty()) {
            null
        } else {
            AnsiLog.toAnnotatedString(logText, defaultColor = logColor)
        }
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
        if (!empty && followBottom) {
            automaticScroll = true
            try {
                withFrameNanos { }
                scrollState.scrollTo(scrollState.maxValue)
            } finally {
                automaticScroll = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(panelColor)
            .padding(contentPadding),
    ) {
        if (empty) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.logs_empty_title),
                    style = logMonoTextStyle(logColor.copy(alpha = 0.72f)),
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.logs_empty_body),
                    style = logMonoTextStyle(logColor.copy(alpha = 0.42f)),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        } else if (annotatedLog != null) {
            SelectionContainer(modifier = Modifier.fillMaxSize()) {
                Text(
                    text = annotatedLog,
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    style = logTextStyle,
                )
            }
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
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 4.dp, bottom = 4.dp),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = LogPanelColors.accent,
                ),
            ) {
                Text(stringResource(R.string.back_to_bottom))
            }
        }
    }
}
