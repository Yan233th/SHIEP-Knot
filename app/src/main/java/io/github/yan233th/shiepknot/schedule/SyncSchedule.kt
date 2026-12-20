package io.github.yan233th.shiepknot.schedule

import java.io.IOException
import java.net.Proxy
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal sealed interface SyncSource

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
    kind: ScheduleKind,
    store: PersonalScheduleStore,
    readPassword: () -> String,
) {
    val session = EamsSession(proxy, currentCoroutineContext())
    session.login(username, readPassword)
    store.updateSchedule(username, term.id, kind) {
        when (it) {
            ScheduleKind.Course -> session.courses(term)
            ScheduleKind.Exam -> session.exams(term.id)
        }
    }
}

internal suspend fun PersonalScheduleStore.updateSchedule(
    account: String,
    term: TermId,
    kind: ScheduleKind,
    query: (ScheduleKind) -> List<ScheduleEvent>,
) {
    val context = currentCoroutineContext()
    context.ensureActive()
    val events = query(kind)
    // Serialize the final cancellation check and write with local deletions, not the query.
    synchronized(this) {
        context.ensureActive()
        try {
            replace(account, term, kind, events)
        } catch (_: IOException) {
            throw ScheduleSaveException()
        } catch (_: IllegalArgumentException) {
            throw ScheduleSaveException()
        }
    }
}
