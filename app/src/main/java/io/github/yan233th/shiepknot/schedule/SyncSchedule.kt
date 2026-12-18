package io.github.yan233th.shiepknot.schedule

import io.github.yan233th.shiepknot.model.CampusAccount
import java.io.IOException
import java.net.Proxy
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class ScheduleSync(val courseError: IOException?, val examError: IOException?)
internal class ScheduleSaveException : IOException("Could not save the schedule")

internal suspend fun syncSchedule(
    account: CampusAccount,
    proxy: Proxy,
    term: TeachingTerm,
    store: PersonalScheduleStore,
): ScheduleSync {
    val session = EamsSession(proxy, currentCoroutineContext())
    session.login(account.username, account.password)
    var resolvedSemester: String? = null
    fun semesterId(form: String): String =
        resolvedSemester ?: session.semesterId(form, term).also { resolvedSemester = it }
    return store.updateSchedule(account.username, term.id) { kind ->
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
        context.ensureActive()
        return try {
            replace(account, term, kind, events)
            null
        } catch (_: IOException) {
            ScheduleSaveException()
        } catch (_: IllegalArgumentException) {
            ScheduleSaveException()
        }
    }
    return ScheduleSync(update(ScheduleKind.Course), update(ScheduleKind.Exam))
}
