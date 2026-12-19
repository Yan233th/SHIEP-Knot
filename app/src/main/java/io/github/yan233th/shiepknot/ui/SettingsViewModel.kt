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
import io.github.yan233th.shiepknot.campus.CampusWebProfiles
import io.github.yan233th.shiepknot.config.AppSettings
import io.github.yan233th.shiepknot.model.ConnectionConfig
import io.github.yan233th.shiepknot.runtime.TunnelPhase
import io.github.yan233th.shiepknot.runtime.tunnelState
import io.github.yan233th.shiepknot.schedule.CampusData
import io.github.yan233th.shiepknot.schedule.TermId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface ClearTarget {
    data class Semester(val term: TermId) : ClearTarget
    data class Campus(val data: CampusData) : ClearTarget
    data object OtherSchedules : ClearTarget
    data object Web : ClearTarget
    data object Password : ClearTarget
    data object Account : ClearTarget
}

internal class SettingsViewModel(private val app: Application) : AndroidViewModel(app) {
    private val settings = AppSettings(app)
    var profile by mutableStateOf(settings.readProfile())
        private set
    var target by mutableStateOf<ClearTarget?>(null)
    var clearing by mutableStateOf(false)
        private set
    var dataRevision by mutableIntStateOf(0)
        private set

    fun readPassword() = settings.readPassword(profile.username)

    fun save(server: String, username: String, password: String?, schedule: () -> ScheduleViewModel): ConnectionConfig? {
        return try {
            profile = settings.save(server, username, password)
            if (password != null) schedule().cancelSync()
            Toast.makeText(app, R.string.settings_saved, Toast.LENGTH_SHORT).show()
            profile
        } catch (error: IllegalArgumentException) {
            Toast.makeText(app, error.message, Toast.LENGTH_SHORT).show()
            null
        } catch (_: Exception) {
            Toast.makeText(app, R.string.credential_save_failed, Toast.LENGTH_SHORT).show()
            null
        }
    }

    fun confirm(schedule: ScheduleViewModel) {
        val action = target ?: return
        if (clearing) return
        val phase = tunnelState.snapshots.value.phase
        if (action == ClearTarget.Account && phase != TunnelPhase.STOPPED && phase != TunnelPhase.FAILED) {
            target = null
            Toast.makeText(app, R.string.stop_before_removing, Toast.LENGTH_SHORT).show()
            return
        }
        val account = profile.username
        clearing = true
        viewModelScope.launch {
            try {
                withContext(NonCancellable) {
                    when (action) {
                        is ClearTarget.Semester -> schedule.removeTerm(account, action.term)
                        is ClearTarget.Campus -> schedule.clearCampusData(action.data)
                        ClearTarget.OtherSchedules -> schedule.removeOtherSchedules(account)
                        ClearTarget.Password -> {
                            schedule.cancelSync()
                            withContext(Dispatchers.IO) { settings.forgetPassword(account) }
                        }
                        ClearTarget.Account -> {
                            schedule.removeAccountSchedule(account)
                            withContext(Dispatchers.IO) { settings.removeAccount(account) }
                            if (!CampusWebProfiles.clear(app, account)) {
                                Toast.makeText(app, R.string.account_web_clear_failed, Toast.LENGTH_LONG).show()
                            }
                        }
                        ClearTarget.Web -> {
                            val message = if (CampusWebProfiles.clear(app)) R.string.web_data_cleared
                                else R.string.web_data_clear_failed
                            Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            } catch (_: Exception) {
                Toast.makeText(app, R.string.local_data_clear_failed, Toast.LENGTH_SHORT).show()
            } finally {
                if (action == ClearTarget.Password || action == ClearTarget.Account) profile = settings.readProfile()
                if (action != ClearTarget.Web) dataRevision++
                target = null
                clearing = false
            }
        }
    }
}
