package io.github.yan233th.shiepknot.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandIn
import androidx.compose.animation.shrinkOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.schedule.CampusData
import io.github.yan233th.shiepknot.schedule.CampusWeek
import io.github.yan233th.shiepknot.schedule.ScheduleKind
import io.github.yan233th.shiepknot.schedule.SyncAction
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
internal fun ScheduleActions(
    schedule: ScheduleViewModel,
    username: String,
    page: CampusWeek,
    canImport: Boolean,
    onSync: (SyncAction) -> Unit,
    navigation: @Composable () -> Unit,
) {
    val menu = remember { MutableTransitionState(false) }
    val sync by schedule.syncState.collectAsState()
    var bar by remember { mutableStateOf(IntSize.Zero) }
    Box {
        Row(Modifier.onSizeChanged { bar = it }) {
            IconButton(onClick = { menu.targetState = true }, enabled = !sync.syncing) {
                if (sync.syncing) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Outlined.Sync, stringResource(R.string.schedule_sync))
                }
            }
            navigation()
        }
        SyncPopup(menu, bar) {
            val select: (SyncAction) -> Unit = {
                if (menu.targetState) {
                    menu.targetState = false
                    onSync(it)
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { menu.targetState = false }) {
                    Icon(Icons.Outlined.Close, stringResource(R.string.schedule_close_sync))
                }
                TextButton(
                    onClick = { select(SyncAction.All) },
                    enabled = canImport,
                    contentPadding = MenuDefaults.DropdownMenuItemContentPadding,
                ) {
                    Text(stringResource(R.string.sync_all))
                }
            }
            HorizontalDivider()
            SyncSources(schedule, username, page, canImport, select)
        }
    }
}

@Composable
private fun SyncPopup(menu: MutableTransitionState<Boolean>, bar: IntSize, content: @Composable () -> Unit) {
    if (menu.isIdle && !menu.targetState) return
    // The first square of the week controls is the Sync button, in either layout direction.
    val button = IntSize(bar.height, bar.height)
    Popup(
        alignment = Alignment.TopStart,
        onDismissRequest = { menu.targetState = false },
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            shape = ShiepPanelShape,
            color = MenuDefaults.containerColor,
            tonalElevation = MenuDefaults.TonalElevation,
            shadowElevation = MenuDefaults.ShadowElevation,
        ) {
            AnimatedVisibility(
                visibleState = menu,
                enter = expandIn(tween(220), Alignment.TopStart, initialSize = { button }),
                exit = shrinkOut(tween(160), Alignment.TopStart, targetSize = { button }),
            ) {
                Column(Modifier.width(with(LocalDensity.current) { bar.width.toDp() })) { content() }
            }
        }
    }
}

@Composable
private fun SyncSources(
    schedule: ScheduleViewModel,
    username: String,
    page: CampusWeek,
    canImport: Boolean,
    select: (SyncSource) -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        val term = page.term?.id
        var summary by remember(term, username) { mutableStateOf<SyncSummary?>(null) }
        LaunchedEffect(term, username) {
            if (term != null) summary = schedule.syncSummary(username, term)
        }

        val calendar = when {
            term != null -> stringResource(R.string.sync_term, term.year.replace('-', '–'), term.number)
            page.schoolBreak != null -> breakLabel(page.schoolBreak)
            else -> null
        }
        SyncHeading(stringResource(R.string.sync_public_data))
        SyncItem(CampusData.Calendars, calendar, select)
        SyncItem(CampusData.Classrooms, summary?.let { syncedOn(it.classrooms) }, select)
        HorizontalDivider(Modifier.padding(top = 4.dp, bottom = 8.dp))
        SyncHeading(stringResource(R.string.sync_eams), stringResource(R.string.campus_network))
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

@Composable
private fun SyncHeading(title: String, requirement: String? = null) {
    val style = MaterialTheme.typography.labelSmall
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth()
            .padding(MenuDefaults.DropdownMenuItemContentPadding)
            .padding(top = 4.dp, bottom = 7.dp)
            .semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, Modifier.weight(1f), style = style, color = ink)
        if (requirement != null) Text(requirement, style = style, color = ink)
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
        text = {
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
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
