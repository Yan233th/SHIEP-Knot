package io.github.yan233th.shiepknot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.schedule.ScheduleEvent
import io.github.yan233th.shiepknot.schedule.ScheduleKind
import io.github.yan233th.shiepknot.schedule.bellSchedule
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val eventDate = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH)
private val eventTime = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

internal data class PeriodBlock(val periods: IntRange, val events: List<ScheduleEvent>)

// An overlapping group shares one tap target in the narrow day column.
internal fun periodBlocks(events: List<ScheduleEvent>): List<PeriodBlock> {
    val occupied = events.mapNotNull { event -> event.periods?.let { it to event } }
        .sortedBy { it.first.first }
    return buildList {
        var next = 0
        var first = 1
        while (first <= bellSchedule.size) {
            var last = first
            val entries = buildList {
                while (next < occupied.size && occupied[next].first.first <= last) {
                    val (periods, event) = occupied[next++]
                    add(event)
                    last = maxOf(last, periods.last)
                }
            }
            add(PeriodBlock(first..last, entries))
            first = last + 1
        }
    }
}

@Composable
internal fun TimetableDay(
    day: LocalDate,
    events: List<ScheduleEvent>,
    modifier: Modifier,
    height: (Int, Int) -> Dp,
    onRoom: (Int) -> Unit,
    onEvents: (List<ScheduleEvent>) -> Unit,
) {
    val blocks = remember(events) { periodBlocks(events) }
    val date = remember(day) { day.format(eventDate) }
    Column(modifier) {
        for ((periods, entries) in blocks) {
            val cell = Modifier.fillMaxWidth().height(height(periods.first, periods.last))
            if (entries.isEmpty()) {
                val label = stringResource(R.string.schedule_find_room, date, periods.first)
                Box(cell.clickable(role = Role.Button) { onRoom(periods.first) }
                    .semantics { contentDescription = label })
            } else {
                EventBlock(entries, cell) { onEvents(entries) }
            }
        }
    }
}

@Composable
private fun EventBlock(entries: List<ScheduleEvent>, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val event = entries.firstOrNull { it.kind == ScheduleKind.Exam } ?: entries.first()
    val exam = event.kind == ScheduleKind.Exam
    val ink = if (exam) colors.tertiary else colors.primary
    val shape = RoundedCornerShape(ShiepDimens.wellRadiusSmall)
    Column(
        modifier.padding(1.dp).clip(shape).background(colors.surfaceContainerLow)
            .border(ShiepDimens.stroke, ink.copy(alpha = 0.65f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 2.dp),
    ) {
        if (exam || entries.size > 1) {
            val kind = if (exam) stringResource(R.string.schedule_exam) else ""
            val more = if (entries.size > 1) stringResource(R.string.schedule_more_events, entries.size - 1) else ""
            Text(listOf(kind, more).filter(String::isNotEmpty).joinToString(" "),
                style = type.labelSmall, color = ink, maxLines = 1)
        }
        Text(event.title, style = type.labelMedium, color = colors.onSurface,
            maxLines = 4, overflow = TextOverflow.Ellipsis)
        if (event.location.isNotBlank()) Text(event.location, style = type.bodySmall,
            color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun OffGridEvents(events: List<ScheduleEvent>, onClick: (ScheduleEvent) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 8.dp)) {
        items(events) { event ->
            TextButton(onClick = { onClick(event) }) {
                Text("${event.date.format(eventDate)} · ${event.start.format(eventTime)}  ${event.title}")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EventDetails(events: List<ScheduleEvent>, onDismiss: () -> Unit) {
    val type = MaterialTheme.typography
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(events) { event ->
                Column {
                    val kind = stringResource(if (event.kind == ScheduleKind.Exam) R.string.schedule_exam else R.string.schedule_course)
                    Text("$kind · ${event.date.format(eventDate)}", style = type.labelMedium, color = secondary)
                    Text(event.title, style = type.titleLarge)
                    Text("${event.start.format(eventTime)}–${event.end.format(eventTime)}", style = type.bodyMedium)
                    if (event.location.isNotBlank()) Text(event.location, style = type.bodyMedium, color = secondary)
                }
            }
        }
    }
}
