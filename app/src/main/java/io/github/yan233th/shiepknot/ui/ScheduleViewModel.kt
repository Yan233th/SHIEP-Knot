package io.github.yan233th.shiepknot.ui

import android.app.Application
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.yan233th.shiepknot.R
import io.github.yan233th.shiepknot.campus.CampusSignInException
import io.github.yan233th.shiepknot.config.AppSettings
import io.github.yan233th.shiepknot.schedule.CampusData
import io.github.yan233th.shiepknot.schedule.CampusUsage
import io.github.yan233th.shiepknot.schedule.EamsServerException
import io.github.yan233th.shiepknot.schedule.PersonalScheduleStore
import io.github.yan233th.shiepknot.schedule.RoomDay
import io.github.yan233th.shiepknot.schedule.RoomRepository
import io.github.yan233th.shiepknot.schedule.SavedPart
import io.github.yan233th.shiepknot.schedule.SavedSchedule
import io.github.yan233th.shiepknot.schedule.SavedTerm
import io.github.yan233th.shiepknot.schedule.ScheduleKind
import io.github.yan233th.shiepknot.schedule.ScheduleSaveException
import io.github.yan233th.shiepknot.schedule.ScheduleSync
import io.github.yan233th.shiepknot.schedule.SyncAction
import io.github.yan233th.shiepknot.schedule.SyncSource
import io.github.yan233th.shiepknot.schedule.SyncTarget
import io.github.yan233th.shiepknot.schedule.TeachingTerm
import io.github.yan233th.shiepknot.schedule.TermId
import io.github.yan233th.shiepknot.schedule.resolveSyncTarget
import io.github.yan233th.shiepknot.schedule.syncSchedule
import java.io.IOException
import java.net.Proxy
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class RoomLookup(
    val date: LocalDate,
    val initialPeriod: Int,
    val day: RoomDay? = null,
    val loading: Boolean = true,
    val failed: Boolean = false,
)

internal data class LocalData(
    val terms: List<SavedTerm>,
    val otherSchedules: Boolean,
    val campus: List<CampusUsage>,
)

internal data class SyncSummary(
    val classrooms: Instant?,
    val personal: Map<ScheduleKind, SavedPart>?,
)

/** A user request belongs to the activity, not the currently composed tab. */
internal class ScheduleViewModel(application: Application) : AndroidViewModel(application) {
    val rooms by lazy { RoomRepository(application.filesDir) }
    private val store by lazy { PersonalScheduleStore(application.filesDir) }
    private var cached: Pair<String, SavedSchedule>? = null
    var revision by mutableIntStateOf(0)
        private set
    private var active by mutableStateOf<ScheduleSync?>(null)
    val syncing get() = active != null
    val importing get() = active?.action is ScheduleKind || active?.action == SyncAction.All

    fun canClear(data: CampusData) = when (data) {
        CampusData.Calendars -> !syncing
        CampusData.Classrooms -> active?.action != data && active?.action != SyncAction.All
    }

    suspend fun syncSummary(username: String, term: TermId): SyncSummary = withContext(Dispatchers.IO) {
        val personal = try { store.savedParts(username, term) } catch (_: IOException) { null }
        SyncSummary(rooms.classroomUpdatedAt(term), personal)
    }

    suspend fun savedSchedule(username: String): SavedSchedule {
        cached?.takeIf { it.first == username }?.let { return it.second }
        val version = revision
        val result = withContext(Dispatchers.IO) { store.load(username) }
        if (revision == version && !result.incomplete) cached = username to result
        return result
    }

    private fun invalidateEvents() {
        cached = null
        revision++
    }

    suspend fun localData(account: String): LocalData = withContext(Dispatchers.IO) {
        LocalData(store.savedTerms(account), store.hasOtherSchedules(account), rooms.usage())
    }

    suspend fun removeTerm(account: String, term: TermId) {
        check(!importing)
        try {
            withContext(Dispatchers.IO) { store.removeTerm(account, term) }
        } finally {
            invalidateEvents()
        }
    }

    suspend fun removeOtherSchedules(account: String) = withContext(Dispatchers.IO) {
        store.removeOtherSchedules(account)
    }

    suspend fun removeAccountSchedule(account: String) {
        cancelImport()
        withContext(Dispatchers.IO) { store.removeAccount(account) }
    }

    suspend fun clearCampusData(data: CampusData) {
        check(canClear(data))
        dismissRooms()
        rooms.clear(data)
    }

    private var roomJob: Job? = null
    var lookup by mutableStateOf<RoomLookup?>(null)
        private set

    fun lookupRooms(date: LocalDate, period: Int, refresh: Boolean = false) {
        if (!refresh && lookup?.date == date) return
        roomJob?.cancel()
        val request = RoomLookup(date, period, lookup?.takeIf { it.date == date }?.day)
        lookup = request
        roomJob = viewModelScope.launch {
            val result = try {
                request.copy(day = rooms.load(date, refresh), loading = false)
            } catch (_: IOException) {
                request.copy(loading = false, failed = true)
            }
            ensureActive()
            lookup = result
        }
    }

    fun dismissRooms() {
        roomJob?.cancel()
        roomJob = null
        lookup = null
    }

    fun cancelImport() {
        active?.cancelImport()
        invalidateEvents()
    }

    fun sync(settings: AppSettings, monday: LocalDate, selected: SyncAction, route: () -> Proxy?) {
        if (syncing) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val request = ScheduleSync(selected, coroutineContext.job)
            active = request
            val message = try {
                when (selected) {
                    SyncAction.All -> syncAll(request, settings, monday, route)
                    is SyncSource -> {
                        val error = when (selected) {
                            CampusData.Calendars -> if (rooms.refreshCalendar(monday)) null else R.string.calendar_unpublished
                            CampusData.Classrooms -> refreshClassrooms(monday)
                            is ScheduleKind -> importOne(settings, monday, selected, route)
                        }
                        if (error != null) app.getString(error)
                        else app.getString(R.string.schedule_synced, app.getString(selected.label))
                    }
                }
            } catch (_: CampusSignInException) {
                app.getString(R.string.schedule_sign_in_failed)
            } catch (e: EamsServerException) {
                app.getString(R.string.schedule_server_error, e.status)
            } catch (_: ScheduleSaveException) {
                app.getString(R.string.schedule_save_error)
            } catch (_: IOException) {
                app.getString(if (selected is CampusData) R.string.schedule_calendar_error else R.string.schedule_sync_error)
            } finally {
                if (active === request) active = null
            }
            ensureActive()
            Toast.makeText(app, message, Toast.LENGTH_LONG).show()
        }
    }

    private suspend fun syncAll(
        request: ScheduleSync,
        settings: AppSettings,
        monday: LocalDate,
        route: () -> Proxy?,
    ): String {
        val synced = request.syncAll(rooms, monday) { term ->
            val account = settings.readProfile()
            val proxy = route()
            if (proxy == null || account.username.isBlank() || !account.hasPassword) {
                emptySet()
            } else {
                val errors = importSchedule(settings, account.username, term, proxy, ScheduleKind.entries)
                ScheduleKind.entries.toSet() - errors.keys
            }
        }
        val app = getApplication<Application>()
        if (synced.isEmpty()) return app.getString(R.string.schedule_synced_none)
        val missing = (CampusData.entries + ScheduleKind.entries).filterNot { it in synced }
        if (missing.isEmpty()) return app.getString(R.string.schedule_synced_all)
        return app.getString(R.string.schedule_not_synced, missing.joinToString { app.getString(it.label) })
    }

    private suspend fun refreshClassrooms(monday: LocalDate): Int? {
        val term = rooms.ensureTerm(monday) ?: return R.string.schedule_term_needed
        return try {
            if (rooms.refreshClassrooms(term)) null else R.string.room_unpublished
        } catch (_: IOException) {
            R.string.classroom_sync_error
        }
    }

    private suspend fun importOne(
        settings: AppSettings,
        monday: LocalDate,
        kind: ScheduleKind,
        route: () -> Proxy?,
    ): Int? {
        val account = settings.readProfile()
        if (account.username.isBlank() || !account.hasPassword) return R.string.schedule_account_needed
        val target = when (val result = resolveSyncTarget(route) { rooms.ensureTerm(monday) }) {
            SyncTarget.VpnChanging -> return R.string.schedule_vpn_changing
            SyncTarget.CalendarUnavailable -> return R.string.schedule_calendar_error
            SyncTarget.NoTerm -> return R.string.schedule_term_needed
            is SyncTarget.Ready -> result
        }
        val errors = importSchedule(settings, account.username, target.term, target.proxy, listOf(kind))
        errors[kind]?.let { throw it }
        return null
    }

    private suspend fun importSchedule(
        settings: AppSettings,
        username: String,
        term: TeachingTerm,
        proxy: Proxy,
        kinds: List<ScheduleKind>,
    ): Map<ScheduleKind, IOException> {
        val errors = withContext(Dispatchers.IO) {
            syncSchedule(username, proxy, term, kinds, store) { settings.readPassword(username) }
        }
        if (errors.size < kinds.size) invalidateEvents()
        return errors
    }
}
