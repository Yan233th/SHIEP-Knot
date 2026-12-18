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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.campus.CampusSignInException
import io.github.yan233th.shiepknot.model.CampusAccount
import io.github.yan233th.shiepknot.schedule.PersonalScheduleStore
import io.github.yan233th.shiepknot.schedule.EamsServerException
import io.github.yan233th.shiepknot.schedule.ScheduleSaveException
import io.github.yan233th.shiepknot.schedule.syncSchedule
import io.github.yan233th.shiepknot.schedule.RoomRepository
import io.github.yan233th.shiepknot.schedule.ScheduleEvent
import io.github.yan233th.shiepknot.schedule.TeachingTerm
import io.github.yan233th.shiepknot.schedule.bellSchedule
import io.github.yan233th.shiepknot.schedule.weekStart
import java.io.IOException
import java.net.Proxy
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val dateAndWeekday = DateTimeFormatter.ofPattern("M/d/yy EEE", Locale.ENGLISH)
private val weekday = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val numericDate = DateTimeFormatter.ofPattern("M/d", Locale.ENGLISH)
private const val gutterFraction = 0.08f

@Composable
internal fun SchedulePage(
    padding: PaddingValues,
    selectedEpochDay: Long?,
    account: CampusAccount,
    campusProxy: () -> Proxy?,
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
    val repository = remember(context) { RoomRepository(context.filesDir) }
    val store = remember(context) { PersonalScheduleStore(context.filesDir) }
    val scope = rememberCoroutineScope()
    var events by remember(account.username) { mutableStateOf(emptyList<ScheduleEvent>()) }
    var syncing by remember { mutableStateOf(false) }
    var calendarRevision by remember { mutableIntStateOf(0) }
    LaunchedEffect(store, account.username) {
        try {
            events = withContext(Dispatchers.IO) { store.load(account.username) }
        } catch (_: IOException) {
            Toast.makeText(context, R.string.schedule_cache_error, Toast.LENGTH_SHORT).show()
        }
    }
    fun sync() {
        if (syncing || campusProxy() == null) return
        if (account.username.isBlank() || account.password.isBlank()) {
            Toast.makeText(context, R.string.schedule_account_needed, Toast.LENGTH_SHORT).show()
            return
        }
        syncing = true
        scope.launch {
            try {
                val term = repository.teachingTerm(start, retryMissing = true)
                if (term == null) {
                    Toast.makeText(context, R.string.schedule_term_needed, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                calendarRevision++
                val proxy = campusProxy() ?: return@launch
                val result = withContext(Dispatchers.IO) { syncSchedule(account, proxy, term, store) }
                if (result.courseError == null || result.examError == null) {
                    events = try {
                        withContext(Dispatchers.IO) { store.load(account.username) }
                    } catch (_: IOException) {
                        Toast.makeText(context, R.string.schedule_cache_error, Toast.LENGTH_LONG).show()
                        return@launch
                    }
                }
                val message = if (result.courseError == null && result.examError == null) {
                    context.getString(R.string.schedule_synced)
                } else {
                    context.getString(R.string.schedule_sync_parts,
                        context.syncStatus(result.courseError), context.syncStatus(result.examError))
                }
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            } catch (_: CampusSignInException) {
                Toast.makeText(context, R.string.schedule_sign_in_failed, Toast.LENGTH_LONG).show()
            } catch (e: EamsServerException) {
                Toast.makeText(context, context.getString(R.string.schedule_server_error, e.status), Toast.LENGTH_LONG).show()
            } catch (_: IOException) {
                Toast.makeText(context, R.string.schedule_sync_error, Toast.LENGTH_LONG).show()
            } finally {
                syncing = false
            }
        }
    }
    val currentTerm = rememberTeachingTerm(repository, thisMonday, calendarRevision)
    val currentWeek = currentTerm?.weekInView(thisMonday)
    val pageTerm = if (start == thisMonday) currentTerm else rememberTeachingTerm(repository, start, calendarRevision)
    val pageWeek = pageTerm?.weekInView(start)
    val weekEvents = remember(start, events) {
        val next = start.plusWeeks(1)
        events.filter { it.date >= start && it.date < next }
    }
    var roomDate by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickingWeek by rememberSaveable { mutableStateOf(false) }
    var roomPeriod by rememberSaveable { mutableIntStateOf(1) }
    var selectedEvents by remember(start, weekEvents) { mutableStateOf(emptyList<ScheduleEvent>()) }
    fun select(date: LocalDate) = onDate(date.takeUnless { it == today }?.toEpochDay())

    Column(Modifier.fillMaxSize().padding(padding)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).clickable(role = Role.Button,
                onClickLabel = stringResource(R.string.schedule_choose_week)) { pickingWeek = true }) {
                Text(selectedDate.format(dateAndWeekday), style = type.titleMedium)
                val weekSummary = when {
                    start == thisMonday -> stringResource(R.string.schedule_current_week)
                    currentWeek != null -> stringResource(R.string.schedule_current_week_number, currentWeek)
                    else -> stringResource(R.string.schedule_current_week_range,
                        thisMonday.format(numericDate), thisMonday.plusDays(6).format(numericDate))
                }
                Text(stringResource(R.string.schedule_week_summary, pageWeek?.toString() ?: "?", weekSummary), style = type.bodySmall,
                    color = colors.onSurfaceVariant)
            }
            IconButton(onClick = ::sync, enabled = !syncing && campusProxy() != null) {
                if (syncing) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Outlined.Sync, stringResource(R.string.schedule_sync))
                }
            }
            IconButton(onClick = { select(selectedDate.minusWeeks(1)) }) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.schedule_previous))
            }
            IconButton(onClick = { onDate(null) }, enabled = selectedEpochDay != null) {
                Icon(Icons.Outlined.Today, stringResource(R.string.schedule_go_to_today))
            }
            IconButton(onClick = { select(selectedDate.plusWeeks(1)) }) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.schedule_next))
            }
        }
        val offGrid = remember(weekEvents) { weekEvents.filter { it.periods == null } }
        if (offGrid.isNotEmpty()) OffGridEvents(offGrid) { selectedEvents = listOf(it) }
        val todayLabel = stringResource(R.string.schedule_today)
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
            Spacer(Modifier.fillMaxWidth(gutterFraction))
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
                    Text(day.format(weekday), style = type.labelMedium, color = ink, fontWeight = weight)
                    Text(day.format(numericDate), style = type.labelSmall, color = ink, fontWeight = weight)
                }
            }
        }
        PeriodGrid(secondaryInk, start, weekEvents, { date, period ->
            roomDate = date.toEpochDay()
            roomPeriod = period
        }, { selectedEvents = it })
    }
    roomDate?.let { day ->
        RoomLookupSheet(repository = repository, date = LocalDate.ofEpochDay(day), initialPeriod = roomPeriod,
            onDate = { roomDate = it.toEpochDay() }, onDismiss = { roomDate = null })
    }
    if (pickingWeek) {
        ScheduleDatePicker(selectedDate, ::select) { pickingWeek = false }
    }
    if (selectedEvents.isNotEmpty()) EventDetails(selectedEvents, events, pageTerm) { selectedEvents = emptyList() }
}

private fun Context.syncStatus(error: IOException?): String = when (error) {
    null -> getString(R.string.schedule_status_updated)
    is EamsServerException -> getString(R.string.schedule_status_http, error.status)
    is CampusSignInException -> getString(R.string.schedule_status_sign_in)
    is ScheduleSaveException -> getString(R.string.schedule_status_save_failed)
    else -> getString(R.string.schedule_status_unavailable)
}

@Composable
private fun rememberTeachingTerm(repository: RoomRepository, date: LocalDate, revision: Int): TeachingTerm? {
    var term by remember(repository, date) { mutableStateOf<TeachingTerm?>(null) }
    LaunchedEffect(repository, date, revision) {
        term = try { repository.teachingTerm(date) } catch (_: IOException) { null }
    }
    return term
}

@Composable
private fun PeriodGrid(
    secondaryInk: Color,
    start: LocalDate,
    events: List<ScheduleEvent>,
    onRoom: (LocalDate, Int) -> Unit,
    onEvents: (List<ScheduleEvent>) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val singleDigit = TextStyle(
        fontFamily = remember { FontFamily(Typeface.create("sans-serif-light", Typeface.NORMAL)) },
        fontSize = 24.sp,
        textGeometricTransform = TextGeometricTransform(scaleX = 1.05f),
    )
    val doubleDigit = singleDigit.copy(fontSize = 22.sp)
    val time = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 11.sp, fontWeight = FontWeight.Normal)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gutter = maxWidth * gutterFraction
        val count = bellSchedule.size
        val density = LocalDensity.current
        val window = LocalWindowInfo.current.containerSize
        val aspect = window.height.toFloat() / window.width.coerceAtLeast(1)
        val totalPx = timetableHeightPx(aspect, constraints.maxHeight, count,
            shortSidePx = minOf(window.width, window.height))
        fun boundary(row: Int) = totalPx * row / count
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
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(gutter))
                val byDay = remember(events) { events.groupBy { it.date } }
                repeat(7) { index ->
                    val day = start.plusDays(index.toLong())
                    TimetableDay(day, byDay[day].orEmpty(), Modifier.weight(1f),
                        height = { first, last -> with(density) { (boundary(last) - boundary(first - 1)).toDp() } },
                        onRoom = { period -> onRoom(day, period) }, onEvents = onEvents)
                }
            }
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
