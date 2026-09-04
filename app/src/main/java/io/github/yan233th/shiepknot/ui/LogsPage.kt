package io.github.yan233th.shiepknot.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.runtime.TunnelSnapshot
import io.github.yan233th.shiepknot.ui.log.AnsiLog
import io.github.yan233th.shiepknot.ui.log.LogInfoPanel
import io.github.yan233th.shiepknot.ui.log.rememberLogEnvironmentInfo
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
    snapshot: TunnelSnapshot,
    contentPadding: PaddingValues,
) {
    val logText = snapshot.logText
    val darkTheme = isSystemInDarkTheme()
    val panelColor = LogPanelColors.background(darkTheme)
    val logColor = LogPanelColors.text
    val logTextStyle = logMonoTextStyle(logColor)
    val empty = logText.isEmpty()
    val envInfo = rememberLogEnvironmentInfo()

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer()
    var followBottom by remember { mutableStateOf(true) }
    var automaticScroll by remember { mutableStateOf(false) }
    var logViewportWidthPx by remember { mutableIntStateOf(0) }
    var horizontalOffsetPx by remember { mutableFloatStateOf(0f) }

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

    val logContentWidthPx = remember(lines, logTextStyle, textMeasurer) {
        val columns = lines?.maxOfOrNull { it.text.length } ?: 0
        if (columns == 0) {
            0
        } else {
            textMeasurer.measure(
                text = "M".repeat(columns + 1),
                style = logTextStyle,
                softWrap = false,
                maxLines = 1,
            ).size.width
        }
    }
    val maxHorizontalOffsetPx =
        (logContentWidthPx - logViewportWidthPx).coerceAtLeast(0).toFloat()
    val horizontalScrollState = rememberScrollableState { delta ->
        val previous = horizontalOffsetPx
        horizontalOffsetPx = (previous - delta).coerceIn(0f, maxHorizontalOffsetPx)
        previous - horizontalOffsetPx
    }

    LaunchedEffect(maxHorizontalOffsetPx) {
        horizontalOffsetPx = horizontalOffsetPx.coerceIn(0f, maxHorizontalOffsetPx)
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
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    LogInfoPanel(
                        info = envInfo,
                        modifier = Modifier.align(Alignment.TopStart),
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.logs_empty_title),
                            style = logMonoTextStyle(logColor.copy(alpha = 0.72f)),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = stringResource(R.string.logs_empty_body),
                            style = logMonoTextStyle(logColor.copy(alpha = 0.42f)),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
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
                        modifier = Modifier
                            .fillMaxSize()
                            .scrollable(
                                state = horizontalScrollState,
                                orientation = Orientation.Horizontal,
                            ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        item(key = "log-env-info") {
                            LogInfoPanel(
                                info = envInfo,
                                modifier = Modifier.padding(bottom = 10.dp),
                            )
                        }
                        itemsIndexed(
                            items = data,
                            // Stable-enough keys for append-only rolling buffer.
                            key = { index, line -> "$index:${line.text.hashCode()}" },
                        ) { _, line ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clipToBounds()
                                    .onSizeChanged { logViewportWidthPx = it.width },
                            ) {
                                Text(
                                    text = line,
                                    style = logTextStyle,
                                    softWrap = false,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip,
                                    modifier = Modifier
                                        .graphicsLayer {
                                            translationX = -horizontalOffsetPx
                                        }
                                        .wrapContentWidth(
                                            align = Alignment.Start,
                                            unbounded = true,
                                        ),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showReturnToBottom) {
            Button(
                onClick = {
                    followBottom = true
                    val data = lines ?: return@Button
                    if (data.isEmpty()) return@Button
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
                    .padding(end = 8.dp, bottom = 8.dp),
                shape = RoundedCornerShape(ShiepDimens.controlRadius),
                border = BorderStroke(ShiepDimens.stroke, LogPanelColors.border),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LogPanelColors.chip,
                    contentColor = LogPanelColors.accent,
                ),
                elevation = ButtonDefaults.buttonElevation(
                    defaultElevation = 0.dp,
                    pressedElevation = 0.dp,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.back_to_bottom))
            }
        }
    }
}
