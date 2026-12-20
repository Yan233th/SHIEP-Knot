package io.github.yan233th.shiepknot.ui

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.schedule.CampusData
import io.github.yan233th.shiepknot.schedule.ScheduleKind
import kotlinx.coroutines.CancellationException

@Composable
internal fun LocalDataPage(
    padding: PaddingValues,
    model: SettingsViewModel,
    schedule: ScheduleViewModel,
    back: () -> Unit,
) {
    val account = model.profile.username
    model.target?.let { target ->
        ClearDialog(target, model.clearing, onCancel = { model.target = null }, onConfirm = { model.confirm(schedule) })
    }
    var data by remember(account) { mutableStateOf<LocalData?>(null) }
    var failed by remember { mutableStateOf(false) }
    val sync by schedule.syncState.collectAsState()
    LaunchedEffect(account, schedule.revision, sync, model.dataRevision) {
        try {
            data = schedule.localData(account)
            failed = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            data = null
            failed = true
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(padding)) {
        Row(Modifier.padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.nav_settings))
            }
            Text(stringResource(R.string.local_data), style = MaterialTheme.typography.titleLarge)
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (failed) Text(stringResource(R.string.local_data_read_failed))
            data?.let { saved ->
                if (saved.terms.isNotEmpty() || saved.otherSchedules) {
                    DataGroup(stringResource(R.string.personal_schedule)) {
                        saved.terms.forEachIndexed { index, term ->
                            if (index > 0) HorizontalDivider()
                            val counts = term.counts.map { (kind, count) ->
                                val courses = kind == ScheduleKind.Course
                                if (count == null) {
                                    stringResource(if (courses) R.string.unreadable_courses else R.string.unreadable_exams)
                                } else {
                                    val unit = if (courses) R.plurals.saved_courses else R.plurals.saved_exams
                                    pluralStringResource(unit, count, count)
                                }
                            }
                            DataRow(ClearTarget.Semester(term.id), counts.joinToString(" · "), model,
                                enabled = !sync.importing)
                        }
                        if (saved.otherSchedules) {
                            if (saved.terms.isNotEmpty()) HorizontalDivider()
                            DataRow(ClearTarget.OtherSchedules, stringResource(R.string.other_schedules_detail), model)
                        }
                    }
                }
                if (saved.campus.isNotEmpty()) {
                    DataGroup(stringResource(R.string.campus_data)) {
                        saved.campus.forEachIndexed { index, usage ->
                            if (index > 0) HorizontalDivider()
                            val unit = when (usage.data) {
                                CampusData.Calendars -> R.plurals.saved_years
                                CampusData.Classrooms -> R.plurals.saved_semesters
                            }
                            val count = pluralStringResource(unit, usage.count, usage.count)
                            val size = Formatter.formatFileSize(LocalContext.current, usage.bytes)
                            DataRow(ClearTarget.Campus(usage.data), "$count · $size", model,
                                enabled = sync.canClear(usage.data))
                        }
                    }
                }
            }
            DataGroup(stringResource(R.string.browser)) {
                DataRow(ClearTarget.Web, stringResource(R.string.web_data_detail), model)
            }
            if (account.isNotEmpty()) {
                DataGroup(stringResource(R.string.settings_credentials_title)) {
                    DataRow(ClearTarget.Account, account, model)
                }
            }
        }
    }
}

@Composable
private fun DataGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        FramedPanel(Modifier.fillMaxWidth()) { Column(content = content) }
    }
}

@Composable
private fun DataRow(target: ClearTarget, detail: String, model: SettingsViewModel, enabled: Boolean = true) {
    val title = target.label()
    Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = { model.target = target }, enabled = enabled) {
            Icon(Icons.Outlined.Delete, if (target == ClearTarget.Account) title else stringResource(R.string.clear_item, title))
        }
    }
}

@Composable
private fun ClearTarget.label(): String = when (this) {
    is ClearTarget.Semester -> stringResource(R.string.saved_semester, term.year, term.number)
    is ClearTarget.Campus -> stringResource(when (data) {
        CampusData.Calendars -> R.string.academic_calendars
        CampusData.Classrooms -> R.string.classroom_schedules
    })
    ClearTarget.OtherSchedules -> stringResource(R.string.other_schedules)
    ClearTarget.Web -> stringResource(R.string.web_data)
    ClearTarget.Account -> stringResource(R.string.remove_account)
}

@Composable
private fun ClearDialog(target: ClearTarget, busy: Boolean, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val message = when (target) {
        is ClearTarget.Semester -> R.string.clear_semester_message
        is ClearTarget.Campus -> if (target.data == CampusData.Calendars) R.string.clear_calendars_message
            else R.string.clear_rooms_message
        ClearTarget.OtherSchedules -> R.string.clear_other_schedules_message
        ClearTarget.Web -> R.string.clear_web_data_message
        ClearTarget.Account -> R.string.remove_account_message
    }
    val confirm = if (target == ClearTarget.Account) R.string.remove else R.string.clear
    AlertDialog(
        onDismissRequest = { if (!busy) onCancel() },
        title = { Text(target.label()) },
        text = { Text(stringResource(message)) },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onCancel) { Text(stringResource(R.string.cancel)) }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = onConfirm) {
                Text(stringResource(if (busy) R.string.clearing else confirm))
            }
        },
    )
}
