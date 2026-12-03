package io.github.yan233th.shiepknot.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.schedule.bellSchedule
import io.github.yan233th.shiepknot.schedule.weekStart
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val monthDay = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
private val fullDate = DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH)
private val weekday = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val numericDate = DateTimeFormatter.ofPattern("M/d", Locale.ENGLISH)
private const val gutterFraction = 0.1f

@Composable
internal fun SchedulePage(padding: PaddingValues, selectedMonday: Long?, onWeek: (Long?) -> Unit) {
    val today = rememberToday()
    val thisMonday = today.weekStart()
    val start = selectedMonday?.let(LocalDate::ofEpochDay) ?: thisMonday
    val end = start.plusDays(6)
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    fun select(date: LocalDate) = onWeek(date.takeUnless { it == thisMonday }?.toEpochDay())

    Column(Modifier.fillMaxSize().padding(padding)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.schedule_range,
                    start.format(if (start.year == end.year) monthDay else fullDate),
                    end.format(fullDate)),
                modifier = Modifier.weight(1f), style = type.titleMedium,
            )
            if (start != thisMonday) {
                TextButton(onClick = { onWeek(null) }) { Text(stringResource(R.string.schedule_this_week)) }
            }
            IconButton(onClick = { select(start.minusWeeks(1)) }) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.schedule_previous))
            }
            IconButton(onClick = { select(start.plusWeeks(1)) }) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.schedule_next))
            }
        }
        val todayLabel = stringResource(R.string.schedule_today)
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
            Spacer(Modifier.fillMaxWidth(gutterFraction))
            repeat(7) { index ->
                val day = start.plusDays(index.toLong())
                val isToday = day == today
                val ink = if (isToday) colors.primary else colors.onSurfaceVariant
                val weight = if (isToday) FontWeight.Bold else FontWeight.Normal
                Column(
                    Modifier.weight(1f).clearAndSetSemantics {
                        contentDescription = day.format(DateTimeFormatter.ISO_LOCAL_DATE)
                        if (isToday) stateDescription = todayLabel
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(day.format(weekday), style = type.labelMedium, color = ink, fontWeight = weight)
                    Text(day.format(numericDate), style = type.labelSmall, color = ink, fontWeight = weight)
                }
            }
        }
        PeriodGrid()
    }
}

@Composable
private fun PeriodGrid() {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gutter = maxWidth * gutterFraction
        val count = bellSchedule.size
        val density = LocalDensity.current
        val minRowPx = with(density) {
            type.labelMedium.lineHeight.roundToPx() + 2 * type.labelSmall.lineHeight.roundToPx()
        }
        val window = LocalWindowInfo.current.containerSize
        val aspect = window.height.toFloat() / window.width.coerceAtLeast(1)
        val totalPx = timetableHeightPx(aspect, constraints.maxHeight, count,
            shortSidePx = minOf(window.width, window.height))
        fun boundary(row: Int) = totalPx * row / count
        val timeWidth = rememberTextMeasurer().measure("00:00", style = type.labelSmall).size.width
        val labelScale = minOf(
            1f,
            (totalPx / count - 2).coerceAtLeast(1).toFloat() / minRowPx.coerceAtLeast(1),
            (with(density) { gutter.toPx() } - 2f).coerceAtLeast(1f) / timeWidth.coerceAtLeast(1),
        )
        fun fitLabel(style: TextStyle): TextStyle = if (labelScale == 1f) style else with(density) {
            style.copy(fontSize = (style.fontSize.toPx() * labelScale).toSp(),
                lineHeight = (style.lineHeight.toPx() * labelScale).toSp())
        }
        val numberStyle = fitLabel(type.labelMedium)
        val timeStyle = fitLabel(type.labelSmall)

        Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Spacer(Modifier.matchParentSize().padding(start = gutter).drawWithCache {
                val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                onDrawBehind {
                    for (column in 1 until 7) {
                        val x = size.width * column / 7
                        drawLine(colors.outlineVariant, Offset(x, 0f), Offset(x, size.height), pathEffect = dash)
                    }
                    for (row in 1 until count) {
                        val y = boundary(row).toFloat()
                        drawLine(colors.outlineVariant, Offset(0f, y), Offset(size.width, y), pathEffect = dash)
                    }
                }
            })
            Column {
                bellSchedule.forEachIndexed { index, period ->
                    val number = index + 1
                    val label = stringResource(R.string.schedule_period, number, period.start, period.end)
                    val rowHeight = with(density) { (boundary(number) - boundary(index)).toDp() }
                    Column(
                        Modifier.width(gutter).height(rowHeight).clearAndSetSemantics { contentDescription = label },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(number.toString(), style = numberStyle)
                        Text(period.start, style = timeStyle, color = colors.onSurfaceVariant)
                        Text(period.end, style = timeStyle, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberToday(): LocalDate {
    val context = LocalContext.current
    val focused = LocalWindowInfo.current.isWindowFocused
    var today by remember { mutableStateOf(LocalDate.now()) }
    DisposableEffect(context, focused) {
        if (!focused) return@DisposableEffect onDispose {}
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { today = LocalDate.now() }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_DATE_CHANGED).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }, Context.RECEIVER_NOT_EXPORTED)
        today = LocalDate.now()
        onDispose { context.unregisterReceiver(receiver) }
    }
    return today
}
