package io.github.yan233th.shiepknot.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import io.github.yan233th.shiepknot.schedule.SyncState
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
    monday: LocalDate,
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
            IconButton(onClick = { menu.targetState = true }) { SyncIcon(sync.syncing) }
            navigation()
        }
        SyncPopup(menu, bar) {
            val select: (SyncAction) -> Unit = { if (menu.targetState) onSync(it) }
            val progress: @Composable (SyncAction) -> Unit = { action ->
                sync.active[action]?.let { target ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        if (target != monday && page.term?.weekInView(target) == null) {
                            Text(target.format(targetDate), style = MaterialTheme.typography.labelSmall)
                        }
                    }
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
                    enabled = canImport && sync.canStart(SyncAction.All),
                    contentPadding = MenuDefaults.DropdownMenuItemContentPadding,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.sync_all))
                        progress(SyncAction.All)
                    }
                }
            }
            HorizontalDivider()
            SyncSources(schedule, username, page, sync) { source, detail, count ->
                val enabled = (source is CampusData || canImport) && sync.canStart(source)
                SyncItem(source, detail, enabled, select) { secondary ->
                    if (source in sync.active) progress(source)
                    else if (count != null) Text(count.toString(), style = MaterialTheme.typography.bodyLarge, color = secondary)
                }
            }
        }
    }
}

@Composable
private fun SyncIcon(syncing: Boolean) {
    val modifier = if (syncing) {
        val label = stringResource(R.string.syncing)
        val rotation by rememberInfiniteTransition(label = "sync").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing)),
            label = "rotation",
        )
        Modifier.semantics { stateDescription = label }.graphicsLayer { rotationZ = rotation }
    } else Modifier
    Icon(Icons.Outlined.Sync, stringResource(R.string.schedule_sync), modifier)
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
    sync: SyncState,
    item: @Composable (SyncSource, String?, Int?) -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        val term = page.term?.id
        var summary by remember(term, username) { mutableStateOf<SyncSummary?>(null) }
        LaunchedEffect(term, username, sync.active[CampusData.Classrooms], sync.active[SyncAction.All], schedule.revision) {
            if (term != null) summary = schedule.syncSummary(username, term)
        }

        val calendar = when {
            term != null -> stringResource(R.string.sync_term, term.year.replace('-', '–'), term.number)
            page.schoolBreak != null -> breakLabel(page.schoolBreak)
            else -> null
        }
        SyncHeading(stringResource(R.string.sync_public_data))
        item(CampusData.Calendars, calendar, null)
        item(CampusData.Classrooms, summary?.let { syncedOn(it.classrooms) }, null)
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
            item(kind, detail, part?.count)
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
    enabled: Boolean,
    onSync: (SyncSource) -> Unit,
    trailing: @Composable (Color) -> Unit,
) {
    val type = MaterialTheme.typography
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f)
    // Public labels need the full line. Personal rows already have a slot for the count.
    val besideDetail = source is CampusData && detail != null
    DropdownMenuItem(
        onClick = { onSync(source) },
        enabled = enabled,
        text = {
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(source.label), Modifier.weight(1f), style = type.bodyLarge,
                        fontWeight = FontWeight.Medium)
                    if (!besideDetail) trailing(secondary)
                }
                if (detail != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(detail, Modifier.weight(1f), style = type.bodySmall, color = secondary)
                        if (besideDetail) trailing(secondary)
                    }
                }
            }
        },
    )
}

private val targetDate = DateTimeFormatter.ofPattern("M/d/yy", Locale.ENGLISH)
private val shortDate = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
private val fullDate = DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH)

@Composable
private fun syncedOn(instant: Instant?): String {
    if (instant == null) return stringResource(R.string.sync_never)
    val date = instant.atZone(ZoneId.systemDefault()).toLocalDate()
    val formatter = if (date.year == LocalDate.now().year) shortDate else fullDate
    return stringResource(R.string.sync_date, date.format(formatter))
}
