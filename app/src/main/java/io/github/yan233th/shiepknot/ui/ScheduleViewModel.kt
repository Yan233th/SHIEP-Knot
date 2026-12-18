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
import io.github.yan233th.shiepknot.model.CampusAccount
import io.github.yan233th.shiepknot.schedule.EamsServerException
import io.github.yan233th.shiepknot.schedule.PersonalScheduleStore
import io.github.yan233th.shiepknot.schedule.RoomRepository
import io.github.yan233th.shiepknot.schedule.ScheduleSaveException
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

/** A user-initiated sync belongs to the activity, not the currently composed tab. */
internal class ScheduleViewModel(application: Application) : AndroidViewModel(application) {
    val rooms = RoomRepository(application.filesDir)
    val store = PersonalScheduleStore(application.filesDir)
    var revision by mutableIntStateOf(0)
        private set
    private var job by mutableStateOf<Job?>(null)
    val syncing get() = job != null

    fun cancelSync() {
        job?.cancel()
        job = null
    }

    fun sync(account: CampusAccount, monday: LocalDate, route: () -> Proxy?) {
        if (syncing || route() == null) return
        val app = getApplication<Application>()
        if (account.username.isBlank() || account.password.isBlank()) {
            Toast.makeText(app, R.string.schedule_account_needed, Toast.LENGTH_SHORT).show()
            return
        }
        viewModelScope.launch {
            job = coroutineContext.job
            val message = try {
                val term = rooms.teachingTerm(monday, retryMissing = true)
                if (term == null) {
                    app.getString(R.string.schedule_term_needed)
                } else {
                    val proxy = route() ?: return@launch
                    val result = withContext(Dispatchers.IO) { syncSchedule(account, proxy, term, store) }
                    if (result.courseError == null && result.examError == null) {
                        app.getString(R.string.schedule_synced)
                    } else {
                        app.getString(R.string.schedule_sync_parts,
                            app.syncStatus(result.courseError), app.syncStatus(result.examError))
                    }
                }
            } catch (_: CampusSignInException) {
                app.getString(R.string.schedule_sign_in_failed)
            } catch (e: EamsServerException) {
                app.getString(R.string.schedule_server_error, e.status)
            } catch (_: IOException) {
                app.getString(R.string.schedule_sync_error)
            } finally {
                if (job === coroutineContext.job) {
                    job = null
                    revision++
                }
            }
            ensureActive()
            Toast.makeText(app, message, Toast.LENGTH_LONG).show()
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
