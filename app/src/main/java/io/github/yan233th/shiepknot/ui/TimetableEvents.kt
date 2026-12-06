package io.github.yan233th.shiepknot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.schedule.ScheduleEvent
import io.github.yan233th.shiepknot.schedule.ScheduleKind
import io.github.yan233th.shiepknot.schedule.bellSchedule
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val eventDate = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH)
private val eventTime = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val sectionSuffix = Regex("""\s*\([0-9]{7}\.[0-9]{2}\)$""")
private val courseHues = listOf(
    Color(0xFFCE5078), Color(0xFF5D85D6), Color(0xFFAD6BC9), Color(0xFFD48743),
    Color(0xFF379F99), Color(0xFF8E78D1), Color(0xFFD76E62), Color(0xFF548DAE),
)

internal fun timetableTitle(title: String): String = title.replace(sectionSuffix, "").ifBlank { title }

private fun courseHue(title: String): Color = courseHues[Math.floorMod(title.hashCode(), courseHues.size)]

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
                EventBlock(entries, periods.first == periods.last, cell) { onEvents(entries) }
            }
        }
    }
}

@Composable
private fun EventBlock(entries: List<ScheduleEvent>, singlePeriod: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val event = entries.firstOrNull { it.kind == ScheduleKind.Exam } ?: entries.first()
    val exam = event.kind == ScheduleKind.Exam
    val title = remember(event.title) { timetableTitle(event.title) }
    val fill = if (exam) colors.tertiaryContainer else
        lerp(colors.surface, courseHue(title), if (isSystemInDarkTheme()) 0.42f else 0.56f)
    val ink = if (exam) colors.onTertiaryContainer else colors.onSurface
    val shape = RoundedCornerShape(4.dp)
    val small = type.bodySmall.copy(fontSize = 10.sp, lineHeight = 13.sp, letterSpacing = 0.sp)
    Column(
        modifier.padding(1.dp).clip(shape).background(fill)
            .border(ShiepDimens.stroke, ink.copy(alpha = 0.24f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        if (exam || entries.size > 1) {
            val kind = if (exam) stringResource(R.string.schedule_exam) else ""
            val more = if (entries.size > 1) stringResource(R.string.schedule_more_events, entries.size - 1) else ""
            Text(listOf(kind, more).filter(String::isNotEmpty).joinToString(" "),
                style = small, color = ink, maxLines = 1)
        } else if (!singlePeriod) {
            Text(event.start.format(eventTime), style = small, color = ink, maxLines = 1)
        }
        Text(title, modifier = Modifier.weight(1f, fill = false), style = type.labelMedium.copy(
            fontWeight = FontWeight.SemiBold, lineHeight = 15.sp, letterSpacing = 0.sp),
            color = ink, textAlign = TextAlign.Center, maxLines = if (singlePeriod) 2 else 4,
            overflow = TextOverflow.Ellipsis)
        if (event.location.isNotBlank()) Text(event.location, style = small, color = ink,
            textAlign = TextAlign.Center, maxLines = if (singlePeriod) 1 else 2, overflow = TextOverflow.Ellipsis)
        if (event.instructor.isNotBlank()) Text(event.instructor, style = small, color = ink,
            textAlign = TextAlign.Center, maxLines = if (singlePeriod) 1 else 2, overflow = TextOverflow.Ellipsis)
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
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val kind = stringResource(if (event.kind == ScheduleKind.Exam) R.string.schedule_exam else R.string.schedule_course)
                    Text("$kind · ${event.date.format(eventDate)}", style = type.labelMedium, color = secondary)
                    Text(event.title, style = type.titleLarge)
                    if (event.instructor.isNotBlank()) Text(event.instructor, style = type.bodyMedium, color = secondary)
                    Text("${event.start.format(eventTime)}–${event.end.format(eventTime)}", style = type.bodyMedium)
                    if (event.location.isNotBlank()) Text(event.location, style = type.bodyMedium, color = secondary)
                }
            }
        }
    }
}
