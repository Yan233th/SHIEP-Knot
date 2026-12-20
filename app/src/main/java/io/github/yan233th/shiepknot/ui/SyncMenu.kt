package io.github.yan233th.shiepknot.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.schedule.CampusData
import io.github.yan233th.shiepknot.schedule.CampusWeek
import io.github.yan233th.shiepknot.schedule.ScheduleKind
import io.github.yan233th.shiepknot.schedule.SyncSource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val SyncSource.label: Int
    get() = when (this) {
        CampusData.Calendars -> R.string.academic_calendar
        CampusData.Classrooms -> R.string.classroom_schedules
        ScheduleKind.Course -> R.string.sync_courses
        ScheduleKind.Exam -> R.string.sync_exams
    }

@Composable
internal fun SyncMenu(
    schedule: ScheduleViewModel,
    username: String,
    page: CampusWeek,
    canImport: Boolean,
    onSync: (SyncSource) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val select: (SyncSource) -> Unit = {
        expanded = false
        onSync(it)
    }
    Box {
        IconButton(onClick = { expanded = true }, enabled = !schedule.syncing) {
            if (schedule.syncing) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Outlined.Sync, stringResource(R.string.schedule_sync))
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.width(236.dp),
            shape = ShiepPanelShape,
        ) {
            val term = page.term?.id
            var summary by remember(term, username) { mutableStateOf<SyncSummary?>(null) }
            LaunchedEffect(expanded, term, username) {
                if (expanded && term != null) summary = schedule.syncSummary(username, term)
            }

            val calendar = when {
                term != null -> stringResource(R.string.sync_term, term.year.replace('-', '–'), term.number)
                page.schoolBreak != null -> breakLabel(page.schoolBreak)
                else -> null
            }
            SyncItem(CampusData.Calendars, calendar, select)
            SyncItem(CampusData.Classrooms, summary?.let { syncedOn(it.classrooms) }, select)
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            for (kind in ScheduleKind.entries) {
                val parts = summary?.personal
                val part = parts?.get(kind)
                val detail = when {
                    summary == null -> null
                    parts == null || (part != null && part.count == null) -> stringResource(R.string.sync_unreadable)
                    else -> syncedOn(part?.updatedAt)
                }
                SyncItem(kind, detail, select, count = part?.count, enabled = canImport)
            }
        }
    }
}

@Composable
private fun SyncItem(
    source: SyncSource,
    detail: String?,
    onSync: (SyncSource) -> Unit,
    count: Int? = null,
    enabled: Boolean = true,
) {
    val type = MaterialTheme.typography
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f)
    DropdownMenuItem(
        onClick = { onSync(source) },
        enabled = enabled,
        modifier = Modifier.heightIn(min = 56.dp),
        text = {
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Row {
                    Text(stringResource(source.label), Modifier.weight(1f), style = type.bodyLarge,
                        fontWeight = FontWeight.Medium)
                    if (count != null) Text(count.toString(), style = type.bodyLarge, color = secondary)
                }
                if (detail != null) Text(detail, style = type.bodySmall, color = secondary)
            }
        },
    )
}

private val shortDate = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
private val fullDate = DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH)

@Composable
private fun syncedOn(instant: Instant?): String {
    if (instant == null) return stringResource(R.string.sync_never)
    val date = instant.atZone(ZoneId.systemDefault()).toLocalDate()
    val formatter = if (date.year == LocalDate.now().year) shortDate else fullDate
    return stringResource(R.string.sync_date, date.format(formatter))
}
