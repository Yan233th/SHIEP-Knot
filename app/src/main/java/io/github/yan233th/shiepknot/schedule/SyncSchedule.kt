package io.github.yan233th.shiepknot.schedule

import io.github.yan233th.shiepknot.model.CampusAccount
import java.io.IOException
import java.net.Proxy

internal data class ScheduleSync(val courseError: IOException?, val examError: IOException?)
internal class ScheduleSaveException : IOException("Could not save the schedule")

internal fun syncSchedule(
    account: CampusAccount,
    proxy: Proxy,
    term: TeachingTerm,
    store: PersonalScheduleStore,
): ScheduleSync {
    val session = EamsSession(proxy)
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

internal fun PersonalScheduleStore.updateSchedule(
    account: String,
    term: TermId,
    query: (ScheduleKind) -> List<ScheduleEvent>,
): ScheduleSync {
    fun update(kind: ScheduleKind): IOException? {
        val events = try { query(kind) } catch (e: IOException) { return e }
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
