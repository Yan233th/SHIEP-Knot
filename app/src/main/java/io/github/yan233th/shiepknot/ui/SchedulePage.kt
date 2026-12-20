package io.github.yan233th.shiepknot.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.schedule.CampusWeek
import io.github.yan233th.shiepknot.schedule.RoomRepository
import io.github.yan233th.shiepknot.schedule.ScheduleEvent
import io.github.yan233th.shiepknot.schedule.SchoolBreak
import io.github.yan233th.shiepknot.schedule.SyncAction
import io.github.yan233th.shiepknot.schedule.bellSchedule
import io.github.yan233th.shiepknot.schedule.weekStart
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

private val dateAndWeekday = DateTimeFormatter.ofPattern("M/d/yy EEE", Locale.ENGLISH)
private val weekday = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val numericDate = DateTimeFormatter.ofPattern("M/d", Locale.ENGLISH)
private const val gutterFraction = 0.08f

@Composable
internal fun SchedulePage(
    padding: PaddingValues,
    selectedEpochDay: Long?,
    username: String,
    schedule: ScheduleViewModel,
    canImport: Boolean,
    onSync: (LocalDate, SyncAction) -> Unit,
    onDate: (Long?) -> Unit,
) {
    val today = rememberToday()
    val thisMonday = today.weekStart()
    val selectedDate = selectedEpochDay?.let(LocalDate::ofEpochDay) ?: today
    val start = selectedDate.weekStart()
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val secondaryInk = colors.onSurfaceVariant.copy(alpha = 0.75f)
    val context = LocalContext.current
    val repository = schedule.rooms
    val revision = schedule.revision
    var events by remember(username) { mutableStateOf(emptyList<ScheduleEvent>()) }
    LaunchedEffect(username, revision) {
        try {
            val saved = schedule.savedSchedule(username)
            events = saved.events
            if (saved.incomplete) {
                Toast.makeText(context, R.string.schedule_cache_incomplete, Toast.LENGTH_SHORT).show()
            }
        } catch (_: IOException) {
            Toast.makeText(context, R.string.schedule_cache_error, Toast.LENGTH_SHORT).show()
        }
    }
    val calendarRevision by repository.calendarRevision.collectAsState()
    val current = rememberCampusWeek(repository, today, calendarRevision)
    val currentWeek = current.term?.week(today)
    val page = if (selectedDate == today) current else rememberCampusWeek(repository, selectedDate, calendarRevision)
    val byDay = remember(events) { events.groupBy { it.date } }
    var pickingWeek by rememberSaveable { mutableStateOf(false) }
    var selectedEvents by remember(start, events) { mutableStateOf(emptyList<ScheduleEvent>()) }
    fun select(date: LocalDate) = onDate(date.takeUnless { it == today }?.toEpochDay())

    // The selected date already survives recreation. Never restore a half-finished drag over it.
    val pager = remember(today) {
        PagerState(WeekPages.indexOf(selectedDate)) { WeekPages.count }
    }
    val scope = rememberCoroutineScope()
    fun turn(weeks: Int) {
        scope.launch { pager.animateScrollToPage(pager.targetPage + weeks) }
    }
    fun jump(date: LocalDate) {
        pager.requestScrollToPage(WeekPages.indexOf(date))
        select(date)
    }
    LaunchedEffect(pager.settledPage) {
        val monday = WeekPages.monday(pager.settledPage)
        if (monday != start) select(monday.with(selectedDate.dayOfWeek))
    }

    Column(Modifier.fillMaxSize().padding(padding)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).clickable(role = Role.Button,
                onClickLabel = stringResource(R.string.schedule_choose_week)) { pickingWeek = true }) {
                Text(selectedDate.format(dateAndWeekday), style = type.titleMedium)
                val period = page.schoolBreak?.let { breakLabel(it) }
                    ?: stringResource(R.string.schedule_week, page.term?.week(selectedDate)?.toString() ?: "?")
                val weekSummary = when {
                    start == thisMonday -> stringResource(R.string.schedule_current_week)
                    currentWeek != null -> stringResource(R.string.schedule_current_week_number, currentWeek)
                    current.schoolBreak != null && current.schoolBreak != page.schoolBreak ->
                        stringResource(R.string.schedule_current_break, breakLabel(current.schoolBreak))
                    else -> stringResource(R.string.schedule_current_week_range,
                        thisMonday.format(numericDate), thisMonday.plusDays(6).format(numericDate))
                }
                Text(stringResource(R.string.schedule_week_summary, period, weekSummary), style = type.bodySmall,
                    color = colors.onSurfaceVariant)
            }
            ScheduleActions(schedule, username, start, page, canImport, onSync = { onSync(start, it) }) {
                IconButton(onClick = { turn(-1) }) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.schedule_previous))
                }
                IconButton(onClick = { jump(today) }, enabled = selectedEpochDay != null) {
                    Icon(Icons.Outlined.Today, stringResource(R.string.schedule_go_to_today))
                }
                IconButton(onClick = { turn(1) }) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.schedule_next))
                }
            }
        }
        val offGrid = remember(events, start) { events.filter { it.periods == null && it.date.weekStart() == start } }
        if (offGrid.isNotEmpty()) OffGridEvents(offGrid) { selectedEvents = listOf(it) }
        PeriodGrid(pager, today, secondaryInk, byDay, schedule::lookupRooms) { selectedEvents = it }
    }
    schedule.lookup?.let { lookup ->
        RoomLookupSheet(lookup,
            onDate = { schedule.lookupRooms(it, lookup.initialPeriod) },
            onRefresh = { schedule.lookupRooms(lookup.date, lookup.initialPeriod, refresh = true) },
            onDismiss = schedule::dismissRooms)
    }
    if (pickingWeek) {
        ScheduleDatePicker(selectedDate, ::jump) { pickingWeek = false }
    }
    if (selectedEvents.isNotEmpty()) EventDetails(selectedEvents, events, page.term) { selectedEvents = emptyList() }
}

@Composable
internal fun breakLabel(period: SchoolBreak): String = stringResource(when (period) {
    SchoolBreak.WINTER -> R.string.schedule_winter_break
    SchoolBreak.SUMMER -> R.string.schedule_summer_break
    SchoolBreak.BETWEEN_TERMS -> R.string.schedule_between_terms
})

@Composable
private fun rememberCampusWeek(repository: RoomRepository, date: LocalDate, revision: Int): CampusWeek {
    var week by remember(repository, date) { mutableStateOf(CampusWeek(null, null)) }
    LaunchedEffect(repository, date, revision) {
        week = repository.cachedWeek(date)
    }
    return week
}

@Composable
private fun PeriodGrid(
    pager: PagerState,
    today: LocalDate,
    secondaryInk: Color,
    byDay: Map<LocalDate, List<ScheduleEvent>>,
    onRoom: (LocalDate, Int) -> Unit,
    onEvents: (List<ScheduleEvent>) -> Unit,
) {
    val type = MaterialTheme.typography
    val density = LocalDensity.current
    val header = with(density) { type.labelMedium.lineHeight.toDp() + type.labelSmall.lineHeight.toDp() } + 6.dp
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gutter = maxWidth * gutterFraction
        val count = bellSchedule.size
        val window = LocalWindowInfo.current.containerSize
        val aspect = window.height.toFloat() / window.width.coerceAtLeast(1)
        val viewport = constraints.maxHeight - with(density) { header.roundToPx() }
        val totalPx = timetableHeightPx(aspect, viewport.coerceAtLeast(1), count,
            shortSidePx = minOf(window.width, window.height))
        fun boundary(row: Int) = totalPx * row / count
        fun height(first: Int, last: Int) = with(density) { (boundary(last) - boundary(first - 1)).toDp() }

        // Every page and the fixed time axis have the same viewport and vertical offset.
        val vertical = Modifier.verticalScroll(scroll, overscrollEffect = null)
        Row(Modifier.fillMaxSize()) {
            PeriodLabels(Modifier.padding(top = header).then(vertical), gutter, totalPx, secondaryInk, ::height)
            HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { index ->
                val monday = WeekPages.monday(index)
                Column(Modifier.fillMaxSize()) {
                    WeekDates(monday, today, secondaryInk, header)
                    WeekGrid(vertical, monday, byDay, totalPx, ::height, onRoom, onEvents)
                }
            }
        }
    }
}

@Composable
private fun WeekDates(start: LocalDate, today: LocalDate, secondaryInk: Color, height: Dp) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val todayLabel = stringResource(R.string.schedule_today)
    Row(Modifier.fillMaxWidth().height(height), verticalAlignment = Alignment.CenterVertically) {
        repeat(7) { index ->
            val day = start.plusDays(index.toLong())
            val isToday = day == today
            val ink = if (isToday) colors.onSurface else secondaryInk
            val weight = if (isToday) FontWeight.Bold else FontWeight.Normal
            Column(
                Modifier.weight(1f).clearAndSetSemantics {
                    contentDescription = day.format(DateTimeFormatter.ISO_LOCAL_DATE)
                    if (isToday) stateDescription = todayLabel
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(day.format(weekday), style = type.labelMedium, color = ink, fontWeight = weight, maxLines = 1)
                Text(day.format(numericDate), style = type.labelSmall, color = ink, fontWeight = weight, maxLines = 1)
            }
        }
    }
}

@Composable
private fun WeekGrid(
    modifier: Modifier,
    start: LocalDate,
    byDay: Map<LocalDate, List<ScheduleEvent>>,
    totalPx: Int,
    height: (Int, Int) -> Dp,
    onRoom: (LocalDate, Int) -> Unit,
    onEvents: (List<ScheduleEvent>) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val count = bellSchedule.size
    Row(modifier.fillMaxWidth().drawWithCache {
        val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
        onDrawBehind {
            for (column in 1 until 7) {
                val x = size.width * column / 7
                drawLine(colors.outlineVariant, Offset(x, 0f), Offset(x, size.height), pathEffect = dash)
            }
            for (row in 1 until count) {
                val y = (totalPx * row / count).toFloat()
                drawLine(colors.outlineVariant, Offset(0f, y), Offset(size.width, y), pathEffect = dash)
            }
        }
    }) {
        repeat(7) { index ->
            val day = start.plusDays(index.toLong())
            TimetableDay(day, byDay[day].orEmpty(), Modifier.weight(1f), height,
                onRoom = { period -> onRoom(day, period) }, onEvents = onEvents)
        }
    }
}

@Composable
private fun PeriodLabels(
    modifier: Modifier,
    gutter: Dp,
    totalPx: Int,
    secondaryInk: Color,
    height: (Int, Int) -> Dp,
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val count = bellSchedule.size
    val singleDigit = TextStyle(
        fontFamily = remember { FontFamily(Typeface.create("sans-serif-light", Typeface.NORMAL)) },
        fontSize = 24.sp,
        textGeometricTransform = TextGeometricTransform(scaleX = 1.05f),
    )
    val doubleDigit = singleDigit.copy(fontSize = 22.sp)
    val time = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 11.sp, fontWeight = FontWeight.Normal)
    val measurer = rememberTextMeasurer()
    val singleDigitSize = measurer.measure("0", style = singleDigit).size
    val doubleDigitWidth = measurer.measure("10", style = doubleDigit).size.width
    val timeSize = measurer.measure("00:00", style = time).size
    val insetPx = with(density) { 4.dp.roundToPx() }
    val stackHeight = singleDigitSize.height + 2 * timeSize.height
    val stackWidth = maxOf(timeSize.width, singleDigitSize.width, doubleDigitWidth)
    val labelScale = minOf(
        1f,
        (totalPx / count - insetPx).coerceAtLeast(1).toFloat() / stackHeight,
        (with(density) { gutter.toPx() } - insetPx).coerceAtLeast(1f) / stackWidth,
    )
    fun fitLabel(style: TextStyle): TextStyle = if (labelScale == 1f) style else with(density) {
        style.copy(fontSize = (style.fontSize.toPx() * labelScale).toSp())
    }
    val singleDigitStyle = fitLabel(singleDigit)
    val doubleDigitStyle = fitLabel(doubleDigit)
    val timeStyle = fitLabel(time)
    // Reserve the same number slot in every row so both times line up across periods.
    val numberSlotHeight = with(density) { measurer.measure("0", style = singleDigitStyle).size.height.toDp() }

    Column(modifier) {
        bellSchedule.forEachIndexed { index, period ->
            val number = index + 1
            val label = stringResource(R.string.schedule_period, number, period.start, period.end)
            val rowHeight = height(number, number)
            Column(
                Modifier.width(gutter).height(rowHeight).clearAndSetSemantics { contentDescription = label },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(period.start, style = timeStyle, color = colors.onSurface, maxLines = 1)
                Box(Modifier.height(numberSlotHeight), contentAlignment = Alignment.Center) {
                    Text(number.toString(), style = if (number < 10) singleDigitStyle else doubleDigitStyle,
                        color = colors.onSurface, maxLines = 1)
                }
                Text(period.end, style = timeStyle, color = secondaryInk, maxLines = 1)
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
