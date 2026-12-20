package io.github.yan233th.shiepknot.schedule

import io.github.yan233th.shiepknot.campus.CampusSignInException
import java.io.IOException
import java.net.Proxy
import java.time.LocalDate
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface SyncAction {
    data object All : SyncAction
}

internal sealed interface SyncSource : SyncAction

internal val syncSources: List<SyncSource> = CampusData.entries + ScheduleKind.entries

internal data class SyncState(
    val active: Map<SyncSource, LocalDate> = emptyMap(),
    private val all: Boolean = false,
) {
    val syncing get() = all || active.isNotEmpty()
    val importing get() = all || active.keys.any { it is ScheduleKind }

    fun canStart(action: SyncAction): Boolean = when (action) {
        SyncAction.All -> !syncing
        is SyncSource -> !all && action !in active
    }

    fun canClear(data: CampusData) = when (data) {
        CampusData.Calendars -> !syncing
        CampusData.Classrooms -> canStart(data)
    }
}

/** Admissions, completion and cancellation all run on the activity's main dispatcher. */
internal class ScheduleSync {
    private val progress = MutableStateFlow(SyncState())
    val state = progress.asStateFlow()
    private var personal: Job? = null

    suspend fun submit(action: SyncAction, monday: LocalDate, perform: suspend (SyncAction, LocalDate) -> Unit) {
        val before = progress.value
        if (!before.canStart(action)) return
        // A batch reserves every source until it ends, even as individual rows finish.
        progress.value = when (action) {
            SyncAction.All -> SyncState(syncSources.associateWith { monday }, all = true)
            is SyncSource -> SyncState(before.active + (action to monday))
        }
        if (action !is ScheduleKind) {
            try {
                perform(action, monday)
            } finally {
                if (action is SyncSource) finished(action) else progress.value = SyncState()
            }
            return
        }

        // The first caller owns the session. Later kinds join its work, not its lifetime.
        if (personal != null) return
        val owner = currentCoroutineContext().job
        personal = owner
        try {
            while (true) {
                val kind = ScheduleKind.entries.firstOrNull { it in progress.value.active } ?: break
                perform(kind, progress.value.active.getValue(kind))
                owner.ensureActive()
                finished(kind)
            }
        } finally {
            if (personal === owner) finishImports()
        }
    }

    private fun finished(source: SyncSource) {
        progress.value = progress.value.copy(active = progress.value.active - source)
    }

    fun cancelImport() {
        personal?.cancel()
        finishImports()
    }

    private fun finishImports() {
        personal = null
        progress.value = progress.value.copy(active = progress.value.active.filterKeys { it !is ScheduleKind })
    }

    suspend fun syncAll(
        rooms: RoomRepository,
        monday: LocalDate,
        importPersonal: suspend (TeachingTerm, ScheduleKind) -> Boolean,
    ): Set<SyncSource> = coroutineScope {
        val calendar = async {
            val synced = refresh { rooms.refreshCalendar(monday) }
            finished(CampusData.Calendars)
            // A failed refresh can still leave a usable calendar. Never retry it in the same request.
            synced to rooms.cachedWeek(monday).term
        }
        val imported = mutableSetOf<ScheduleKind>()
        val student = launch {
            val term = calendar.await().second
            for (kind in ScheduleKind.entries) {
                ensureActive()
                if (term != null && refresh { importPersonal(term, kind) }) imported += kind
                finished(kind)
            }
        }
        personal = student
        try {
            val (synced, term) = calendar.await()
            val classrooms = term != null && refresh { rooms.refreshClassrooms(term) }
            finished(CampusData.Classrooms)
            student.join()
            buildSet {
                if (synced) add(CampusData.Calendars)
                if (classrooms) add(CampusData.Classrooms)
                addAll(imported)
            }
        } finally {
            if (personal === student) personal = null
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

internal typealias ScheduleQuery = (TeachingTerm, ScheduleKind) -> List<ScheduleEvent>

internal fun EamsSession.openSchedule(username: String, readPassword: () -> String): ScheduleQuery {
    login(username, readPassword)
    val semesters = mutableMapOf<TermId, String>()
    return { term, kind ->
        fun semester(form: String) = semesters.getOrPut(term.id) { semesterId(form, term.id) }
        when (kind) {
            ScheduleKind.Course -> courses(term, ::semester)
            ScheduleKind.Exam -> exams(term.id, ::semester)
        }
    }
}

/** Local to one import coroutine. Never reuse cookies on a different route. */
internal class ScheduleImport(
    private val account: String,
    private val store: PersonalScheduleStore,
    private val signIn: (Proxy, CoroutineContext) -> ScheduleQuery,
) {
    private var proxy: Proxy? = null
    private var query: ScheduleQuery? = null
    private var failure: IOException? = null

    suspend fun update(route: Proxy, term: TeachingTerm, kind: ScheduleKind) {
        // Bind the session to the owner, not a short-lived withContext child.
        val owner = currentCoroutineContext()
        return withContext(Dispatchers.IO) {
            if (proxy != route) {
                proxy = route
                query = null
                failure = null
            }
            failure?.let { throw it }
            val fetch = query ?: try {
                signIn(route, owner).also { query = it }
            } catch (error: IOException) {
                failure = error
                throw error
            }
            store.updateSchedule(account, term.id, kind) {
                try {
                    fetch(term, kind)
                } catch (error: CampusSignInException) {
                    failure = error
                    throw error
                }
            }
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
