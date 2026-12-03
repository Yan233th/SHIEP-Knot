package io.github.yan233th.shiepknot.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.schedule.weekStart
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val monthDay = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
private val fullDate = DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH)
private val weekday = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val periodGutter = 32.dp
private const val draftPeriodCount = 12

@Composable
internal fun SchedulePage(padding: PaddingValues, selectedMonday: Long?, onWeek: (Long?) -> Unit) {
    val today = rememberToday()
    val thisMonday = today.weekStart()
    val start = selectedMonday?.let(LocalDate::ofEpochDay) ?: thisMonday
    val end = start.plusDays(6)
    fun select(date: LocalDate) = onWeek(date.takeUnless { it == thisMonday }?.toEpochDay())

    Column(Modifier.fillMaxSize().padding(padding)) {
        DestinationHeader(stringResource(R.string.nav_schedule))
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.schedule_range,
                        start.format(if (start.year == end.year) monthDay else fullDate),
                        end.format(fullDate)),
                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                )
                TextButton(onClick = { onWeek(null) }, enabled = start != thisMonday) {
                    Text(stringResource(R.string.schedule_this_week))
                }
                IconButton(onClick = { select(start.minusWeeks(1)) }) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.schedule_previous))
                }
                IconButton(onClick = { select(start.plusWeeks(1)) }) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.schedule_next))
                }
            }
            FramedPanel {
                Column {
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Spacer(Modifier.width(periodGutter))
                        repeat(7) { index ->
                            val day = start.plusDays(index.toLong())
                            val isToday = day == today
                            val todayLabel = stringResource(R.string.schedule_today)
                            Column(
                                Modifier.weight(1f).clearAndSetSemantics {
                                    contentDescription = day.format(DateTimeFormatter.ISO_LOCAL_DATE)
                                    if (isToday) stateDescription = todayLabel
                                },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(day.format(weekday), style = MaterialTheme.typography.labelSmall)
                                Surface(
                                    shape = CircleShape,
                                    color = if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent,
                                ) {
                                    Box(Modifier.sizeIn(minWidth = 32.dp, minHeight = 32.dp), contentAlignment = Alignment.Center) {
                                        Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.titleSmall)
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider()
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        for (period in 1..draftPeriodCount) {
                            val label = stringResource(R.string.schedule_period, period)
                            Row(Modifier.fillMaxWidth().height(52.dp)) {
                                Box(Modifier.width(periodGutter).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                    Text(
                                        period.toString(),
                                        modifier = Modifier.clearAndSetSemantics {
                                            contentDescription = label
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                                repeat(7) {
                                    Box(Modifier.weight(1f).fillMaxHeight()) { VerticalDivider() }
                                }
                            }
                            if (period < draftPeriodCount) HorizontalDivider()
                        }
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
