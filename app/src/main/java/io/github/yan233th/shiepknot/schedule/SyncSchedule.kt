package io.github.yan233th.shiepknot.schedule

import java.io.IOException
import java.net.Proxy
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal sealed interface SyncAction {
    data object All : SyncAction
}

internal sealed interface SyncSource : SyncAction

/** A single user request. The account owns only the personal part of a full sync. */
internal class ScheduleSync(val action: SyncAction, owner: Job) {
    private var personal = owner.takeIf { action is ScheduleKind }

    fun cancelImport() {
        personal?.cancel()
    }

    suspend fun syncAll(
        rooms: RoomRepository,
        monday: LocalDate,
        importPersonal: suspend (TeachingTerm) -> Set<ScheduleKind>,
    ): Set<SyncSource> = coroutineScope {
        val calendar = async {
            val synced = refresh { rooms.refreshCalendar(monday) }
            // A failed refresh can still leave a usable calendar. Never retry it in the same request.
            synced to rooms.cachedWeek(monday).term
        }
        var imported = emptySet<ScheduleKind>()
        val student = launch {
            val term = calendar.await().second ?: return@launch
            try {
                imported = importPersonal(term)
            } catch (_: IOException) {
                ensureActive()
            }
        }
        personal = student
        val (synced, term) = calendar.await()
        val classrooms = term != null && refresh { rooms.refreshClassrooms(term) }
        student.join()
        buildSet {
            if (synced) add(CampusData.Calendars)
            if (classrooms) add(CampusData.Classrooms)
            addAll(imported)
        }
    }

    private suspend fun refresh(block: suspend () -> Boolean): Boolean = try {
        block()
    } catch (_: IOException) {
        currentCoroutineContext().ensureActive()
        false
    }
}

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
    kinds: List<ScheduleKind>,
    store: PersonalScheduleStore,
    readPassword: () -> String,
): Map<ScheduleKind, IOException> {
    val session = EamsSession(proxy, currentCoroutineContext())
    session.login(username, readPassword)
    var semester: String? = null
    fun semesterId(form: String) = semester ?: session.semesterId(form, term.id).also { semester = it }
    return store.updateSchedules(username, term.id, kinds) {
        when (it) {
            ScheduleKind.Course -> session.courses(term, ::semesterId)
            ScheduleKind.Exam -> session.exams(term.id, ::semesterId)
        }
    }
}

internal suspend fun PersonalScheduleStore.updateSchedules(
    account: String,
    term: TermId,
    kinds: List<ScheduleKind>,
    query: (ScheduleKind) -> List<ScheduleEvent>,
): Map<ScheduleKind, IOException> = buildMap {
    for (kind in kinds) {
        try {
            updateSchedule(account, term, kind, query)
        } catch (error: IOException) {
            currentCoroutineContext().ensureActive()
            put(kind, error)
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
