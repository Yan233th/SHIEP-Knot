package io.github.yan233th.shiepknot.ui

import android.app.Application
import android.content.Context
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
import io.github.yan233th.shiepknot.schedule.SavedSchedule
import io.github.yan233th.shiepknot.schedule.SavedTerm
import io.github.yan233th.shiepknot.schedule.ScheduleSaveException
import io.github.yan233th.shiepknot.schedule.SyncTarget
import io.github.yan233th.shiepknot.schedule.TermId
import io.github.yan233th.shiepknot.schedule.resolveSyncTarget
import io.github.yan233th.shiepknot.schedule.syncSchedule
import java.io.IOException
import java.net.Proxy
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

/** A user request belongs to the activity, not the currently composed tab. */
internal class ScheduleViewModel(application: Application) : AndroidViewModel(application) {
    val rooms by lazy { RoomRepository(application.filesDir) }
    private val store by lazy { PersonalScheduleStore(application.filesDir) }
    private var cached: Pair<String, SavedSchedule>? = null
    var revision by mutableIntStateOf(0)
        private set
    private var job by mutableStateOf<Job?>(null)
    val syncing get() = job != null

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
        check(!syncing)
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
        cancelSync()
        withContext(Dispatchers.IO) { store.removeAccount(account) }
    }

    suspend fun clearCampusData(data: CampusData) {
        check(data != CampusData.Calendars || !syncing)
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

    fun cancelSync() {
        job?.cancel()
        job = null
        invalidateEvents()
    }

    fun sync(settings: AppSettings, monday: LocalDate, route: () -> Proxy?) {
        if (syncing) return
        val app = getApplication<Application>()
        val account = settings.readProfile()
        if (account.username.isBlank() || !account.hasPassword) {
            Toast.makeText(app, R.string.schedule_account_needed, Toast.LENGTH_SHORT).show()
            return
        }
        viewModelScope.launch {
            job = coroutineContext.job
            val message = try {
                when (val target = resolveSyncTarget(route) { rooms.ensureTerm(monday) }) {
                    SyncTarget.VpnChanging -> app.getString(R.string.schedule_vpn_changing)
                    SyncTarget.CalendarUnavailable -> app.getString(R.string.schedule_calendar_error)
                    SyncTarget.NoTerm -> app.getString(R.string.schedule_term_needed)
                    is SyncTarget.Ready -> importSchedule(settings, account.username, target)
                }
            } catch (_: CampusSignInException) {
                app.getString(R.string.schedule_sign_in_failed)
            } catch (e: EamsServerException) {
                app.getString(R.string.schedule_server_error, e.status)
            } catch (_: IOException) {
                app.getString(R.string.schedule_sync_error)
            } finally {
                if (job === coroutineContext.job) job = null
            }
            ensureActive()
            Toast.makeText(app, message, Toast.LENGTH_LONG).show()
        }
    }

    private suspend fun importSchedule(settings: AppSettings, username: String, target: SyncTarget.Ready): String {
        val result = withContext(Dispatchers.IO) {
            syncSchedule(username, target.proxy, target.term, store) { settings.readPassword(username) }
        }
        if (result.courseError == null || result.examError == null) invalidateEvents()
        val app = getApplication<Application>()
        return if (result.courseError == null && result.examError == null) {
            app.getString(R.string.schedule_synced)
        } else {
            app.getString(R.string.schedule_sync_parts,
                app.syncStatus(result.courseError), app.syncStatus(result.examError))
        }
    }
}

private fun Context.syncStatus(error: IOException?): String = when (error) {
    null -> getString(R.string.schedule_status_updated)
    is EamsServerException -> getString(R.string.schedule_status_http, error.status)
    is CampusSignInException -> getString(R.string.schedule_status_sign_in)
    is ScheduleSaveException -> getString(R.string.schedule_status_save_failed)
    else -> getString(R.string.schedule_status_unavailable)
}
