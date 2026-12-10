package io.github.yan233th.shiepknot.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.schedule.DailyRoom
import io.github.yan233th.shiepknot.schedule.RoomDay
import io.github.yan233th.shiepknot.schedule.RoomRepository
import io.github.yan233th.shiepknot.schedule.bellSchedule
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val roomDateFormat = DateTimeFormatter.ofPattern("EEE, MMM d, uuuu", Locale.ENGLISH)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RoomLookupSheet(
    repository: RoomRepository,
    date: LocalDate,
    initialPeriod: Int,
    onDate: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    var day by remember(date) { mutableStateOf<RoomDay?>(null) }
    var refresh by remember(date) { mutableIntStateOf(0) }
    var loading by remember(date) { mutableStateOf(true) }
    var failed by remember(date) { mutableStateOf(false) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    val filters = rememberSaveableStateHolder()
    LaunchedEffect(date, refresh) {
        loading = true
        failed = false
        try {
            day = repository.load(date, refresh > 0)
        } catch (_: IOException) {
            failed = true
        } finally {
            loading = false
        }
    }
    if (pickingDate) {
        ScheduleDatePicker(date, onDate) { pickingDate = false }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.room_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = { refresh++ }, enabled = !loading) {
                    Icon(Icons.Outlined.Refresh, stringResource(R.string.room_refresh))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { pickingDate = true }) { Text(date.format(roomDateFormat)) }
                (day as? RoomDay.Available)?.let {
                    Text(stringResource(R.string.room_week, it.week), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (failed) {
                val error = if (day == null) R.string.room_load_failed else R.string.room_refresh_failed
                Text(stringResource(error), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp))
            }
            when (val result = day) {
                is RoomDay.Available -> filters.SaveableStateProvider("roomResults") {
                    RoomResults(result.rooms, initialPeriod)
                }
                RoomDay.OutsideTerm -> StatusText(R.string.room_outside_term)
                RoomDay.Unpublished -> StatusText(R.string.room_unpublished)
                null -> if (loading) CircularProgressIndicator(Modifier.padding(12.dp))
            }
        }
    }
}

@Composable
internal fun ScheduleDatePicker(date: LocalDate, onDate: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    DisposableEffect(context, date) {
        val picker = DatePickerDialog(context, { _, year, month, day ->
            onDate(LocalDate.of(year, month + 1, day))
        }, date.year, date.monthValue - 1, date.dayOfMonth)
        picker.setOnDismissListener { onDismiss() }
        picker.show()
        onDispose { picker.dismiss() }
    }
}

@Composable
private fun RoomResults(rooms: List<DailyRoom>, initialPeriod: Int) {
    var campus by rememberSaveable { mutableStateOf<String?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    var includeLabs by rememberSaveable { mutableStateOf(false) }
    var first by rememberSaveable { mutableIntStateOf(initialPeriod) }
    var last by rememberSaveable { mutableIntStateOf(initialPeriod) }
    val campuses = remember(rooms) { rooms.map { it.campus }.distinct() }
    val selectedCampus = campus?.takeIf { it in campuses }
    val matches = remember(rooms, selectedCampus, search, includeLabs) {
        val query = search.trim()
        rooms.filter { room ->
            (includeLabs || !room.isLab) && (selectedCampus == null || room.campus == selectedCampus) &&
                room.name.contains(query, ignoreCase = true)
        }
    }
    val free = remember(matches, first, last) {
        matches.filter { room -> if (first == 0) !room.free.isNullOrEmpty() else room.isFree(first..last) }
    }
    val unlisted = remember(matches) { matches.filter { it.free == null } }
    val all = stringResource(R.string.room_all_campuses)
    val allPeriods = stringResource(R.string.room_any_period)
    val periodNumbers = 1..bellSchedule.size
    LazyColumn(
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item {
            OutlinedTextField(value = search, onValueChange = { search = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.room_search)) })
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChoiceMenu(selectedCampus ?: all, listOf(all) + campuses) { campus = it.takeUnless { it == all } }
                ChoiceMenu(
                    if (first == 0) allPeriods else stringResource(R.string.room_period, first),
                    listOf(allPeriods) + periodNumbers.map(Int::toString),
                ) { value ->
                    first = value.toIntOrNull() ?: 0
                    last = first
                }
                if (first > 0) {
                    ChoiceMenu(stringResource(R.string.room_through, last),
                        (first..periodNumbers.last).map(Int::toString)) { last = it.toInt() }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth()
                    .toggleable(value = includeLabs, role = Role.Switch) { includeLabs = it }
                    .heightIn(min = 48.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.room_include_labs), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium)
                Switch(checked = includeLabs, onCheckedChange = null)
            }
        }
        item { Text(stringResource(R.string.room_free), style = MaterialTheme.typography.titleSmall) }
        if (free.isEmpty()) item { StatusText(R.string.room_no_matches) }
        items(free) { room ->
            RoomRow(room, room.free.orEmpty().joinToString(", ") { period ->
                if (period.first == period.last) period.first.toString() else "${period.first}–${period.last}"
            })
        }
        if (unlisted.isNotEmpty()) {
            item {
                Text(stringResource(R.string.room_unlisted), Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.titleSmall)
            }
            items(unlisted) { room -> RoomRow(room, null) }
        }
    }
}

@Composable
private fun ChoiceMenu(label: String, options: List<String>, onChoose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(label) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach {
                DropdownMenuItem(text = { Text(it) }, onClick = { open = false; onChoose(it) })
            }
        }
    }
}

@Composable
private fun StatusText(message: Int) {
    Text(stringResource(message), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
}

@Composable
private fun RoomRow(room: DailyRoom, periods: String?) {
    HorizontalDivider()
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(room.name, style = MaterialTheme.typography.bodyLarge)
        Text(if (periods == null) room.campus else stringResource(R.string.room_open_periods, room.campus, periods),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
