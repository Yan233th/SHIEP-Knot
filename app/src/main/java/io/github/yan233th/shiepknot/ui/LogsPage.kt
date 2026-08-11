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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.ui.log.AnsiLog
import io.github.yan233th.shiepknot.ui.log.FontDiagnostics
import io.github.yan233th.shiepknot.ui.log.rememberLogFontProbe
import io.github.yan233th.shiepknot.ui.theme.LogPanelColors
import io.github.yan233th.shiepknot.ui.theme.logMonoTextStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-bleed terminal-like session output. This destination is only logs —
 * no page title chrome, no framed card; bottom nav is provided by the shell.
 *
 * Rendering is line-virtualized ([LazyColumn]) and ANSI parse runs off the
 * main thread so opening the tab during a page transition does not hitch.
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

    // One-shot platform + Compose font probe → logcat tag ShiepFont + on-screen strip.
    val platformFontReport = remember { FontDiagnostics.platformReport().also { FontDiagnostics.logPlatform() } }
    val composeFontReport = rememberLogFontProbe(logTextStyle)
    val fontProbeText = remember(platformFontReport, composeFontReport) {
        buildString {
            appendLine("── font probe (remove later) ──")
            appendLine(platformFontReport)
            appendLine(composeFontReport)
            appendLine("glyph check: iiiiiiiiii")
            appendLine("glyph check: WWWWWWWWWW")
            append("── end font probe ──")
        }
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var followBottom by remember { mutableStateOf(true) }
    var automaticScroll by remember { mutableStateOf(false) }

    // Parse off the UI thread; first frames only paint the terminal background.
    val lines by produceState<List<AnnotatedString>?>(initialValue = null, logText, logColor) {
        if (logText.isEmpty()) {
            value = emptyList()
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            AnsiLog.toAnnotatedLines(logText, defaultColor = logColor)
        }
    }

    val showReturnToBottom by remember {
        derivedStateOf {
            val data = lines
            !empty &&
                data != null &&
                data.isNotEmpty() &&
                !followBottom &&
                (listState.canScrollForward || listState.firstVisibleItemIndex < data.lastIndex)
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
            val lastIndex = (layout.totalItemsCount - 1).coerceAtLeast(0)
            val atBottom = lastIndex <= 0 || lastVisible >= lastIndex - 1
            Triple(listState.isScrollInProgress, atBottom, automaticScroll)
        }.collect { (isScrolling, atBottom, isAutomatic) ->
            if (isScrolling && !isAutomatic) {
                followBottom = atBottom
            }
        }
    }

    LaunchedEffect(lines, followBottom) {
        val data = lines ?: return@LaunchedEffect
        if (data.isEmpty() || !followBottom) return@LaunchedEffect
        automaticScroll = true
        try {
            listState.scrollToItem(data.lastIndex)
        } finally {
            automaticScroll = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(panelColor)
            .padding(contentPadding),
    ) {
        when {
            empty -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.Top,
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text(
                        text = fontProbeText,
                        style = logMonoTextStyle(logColor.copy(alpha = 0.85f)),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.logs_empty_title),
                        style = logMonoTextStyle(logColor.copy(alpha = 0.72f)),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                    )
                    Text(
                        text = stringResource(R.string.logs_empty_body),
                        style = logMonoTextStyle(logColor.copy(alpha = 0.42f)),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                    )
                }
            }
            lines == null -> {
                // Keep the terminal surface up during parse; avoids a blank Material flash.
            }
            else -> {
                val data = lines!!
                SelectionContainer(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        item(key = "font-probe") {
                            Text(
                                text = fontProbeText,
                                style = logTextStyle.copy(color = logColor.copy(alpha = 0.75f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                            )
                        }
                        itemsIndexed(
                            items = data,
                            // Stable-enough keys for append-only rolling buffer.
                            key = { index, line -> "$index:${line.text.hashCode()}" },
                        ) { _, line ->
                            Text(
                                text = line,
                                style = logTextStyle,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }

        if (showReturnToBottom) {
            TextButton(
                onClick = {
                    followBottom = true
                    val data = lines ?: return@TextButton
                    if (data.isEmpty()) return@TextButton
                    coroutineScope.launch {
                        automaticScroll = true
                        try {
                            listState.animateScrollToItem(data.lastIndex)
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
