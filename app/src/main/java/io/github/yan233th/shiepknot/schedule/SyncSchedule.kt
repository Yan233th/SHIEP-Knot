package io.github.yan233th.shiepknot.schedule

import java.io.IOException
import java.net.Proxy
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class ScheduleSync(val courseError: IOException?, val examError: IOException?)
internal class ScheduleSaveException : IOException("Could not save the schedule")

internal sealed interface SyncTarget {
    data object VpnChanging : SyncTarget
    data object CalendarUnavailable : SyncTarget
    data object NoTerm : SyncTarget
    data class Ready(val term: TeachingTerm, val proxy: Proxy) : SyncTarget
}

internal suspend fun resolveSyncTarget(
    route: () -> Proxy?,
    loadTerm: suspend () -> TeachingTerm?,
): SyncTarget {
    if (route() == null) return SyncTarget.VpnChanging
    val term = try {
        loadTerm()
    } catch (_: IOException) {
        return SyncTarget.CalendarUnavailable
    } ?: return SyncTarget.NoTerm
    // The VPN may have changed while the calendar was loading.
    val proxy = route() ?: return SyncTarget.VpnChanging
    return SyncTarget.Ready(term, proxy)
}

internal suspend fun syncSchedule(
    username: String,
    proxy: Proxy,
    term: TeachingTerm,
    store: PersonalScheduleStore,
    readPassword: () -> String,
): ScheduleSync {
    val session = EamsSession(proxy, currentCoroutineContext())
    session.login(username, readPassword)
    var resolvedSemester: String? = null
    fun semesterId(form: String): String =
        resolvedSemester ?: session.semesterId(form, term).also { resolvedSemester = it }
    return store.updateSchedule(username, term.id) { kind ->
        when (kind) {
            ScheduleKind.Course -> session.courses(term, ::semesterId)
            ScheduleKind.Exam -> session.exams(term.id, ::semesterId)
        }
    }
}

internal suspend fun PersonalScheduleStore.updateSchedule(
    account: String,
    term: TermId,
    query: (ScheduleKind) -> List<ScheduleEvent>,
): ScheduleSync {
    val context = currentCoroutineContext()
    fun update(kind: ScheduleKind): IOException? {
        context.ensureActive()
        val events = try { query(kind) } catch (e: IOException) { return e }
        return try {
            // Serialize the final cancellation check and write with local deletions, not the query.
            synchronized(this) {
                context.ensureActive()
                replace(account, term, kind, events)
            }
            null
        } catch (_: IOException) {
            ScheduleSaveException()
        } catch (_: IllegalArgumentException) {
            ScheduleSaveException()
        }
    }
    return ScheduleSync(update(ScheduleKind.Course), update(ScheduleKind.Exam))
}
