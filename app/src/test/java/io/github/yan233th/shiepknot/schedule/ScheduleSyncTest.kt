package io.github.yan233th.shiepknot.schedule

import io.github.yan233th.shiepknot.campus.CampusSignInException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ScheduleSyncTest {
    @get:Rule val files = TemporaryFolder()
    private val term = TermId("2026-2027", 1)
    private val course = ScheduleEvent(term, ScheduleKind.Course, "Test course", LocalDate.of(2026, 10, 1),
        LocalTime.of(8, 20), LocalTime.of(9, 5))
    private val exam = course.copy(kind = ScheduleKind.Exam, title = "Test exam")
    private val monday = LocalDate.of(2026, 9, 14)
    private val calendarTerm = TeachingTerm(term, monday.minusDays(1), monday, monday.plusWeeks(18))

    @Test fun vpnTransitionStopsSyncBeforeOrAfterLoadingTheCalendar() = runBlocking {
        var proxy: Proxy? = null
        val before = resolveSyncTarget({ proxy }) { error("Unexpected calendar lookup") }
        assertSame(SyncTarget.VpnChanging, before)
        proxy = Proxy.NO_PROXY
        val after = resolveSyncTarget({ proxy }) {
            proxy = null
            calendarTerm
        }
        assertSame(SyncTarget.VpnChanging, after)
    }

    @Test fun syncUsesTheCurrentRouteAfterLoadingTheCalendar() = runBlocking {
        var proxy = Proxy.NO_PROXY
        val target = resolveSyncTarget({ proxy }) {
            proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", 1080))
            calendarTerm
        }
        assertEquals(SyncTarget.Ready(calendarTerm, proxy), target)
    }

    @Test fun missingTermAndCalendarFailureAreDistinct() = runBlocking {
        val direct = { Proxy.NO_PROXY }
        assertSame(SyncTarget.NoTerm, resolveSyncTarget(direct) { null })
        assertSame(SyncTarget.CalendarUnavailable, resolveSyncTarget(direct) { throw IOException("Offline") })
    }

    @Test fun onlyTheRequestedKindIsFetchedAndAnEmptyResponseCanClearOnlyThatKind() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        val requests = mutableListOf<ScheduleKind>()
        for (selected in ScheduleKind.entries) {
            store.replace("student", term, ScheduleKind.Course, listOf(course))
            store.replace("student", term, ScheduleKind.Exam, listOf(exam))
            store.updateSchedule("student", term, selected) { kind ->
                requests += kind
                emptyList()
            }
            assertEquals(listOf(course, exam).filter { it.kind != selected }, store.load("student").events)
        }
        assertEquals(ScheduleKind.entries, requests)
    }

    @Test fun aFullImportKeepsOnlyTheFailedPartOfTheOldSchedule() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        val failure = EamsServerException(500)
        for (failed in ScheduleKind.entries) {
            store.replace("student", term, ScheduleKind.Course, listOf(course))
            store.replace("student", term, ScheduleKind.Exam, listOf(exam))
            val queries = mutableListOf<ScheduleKind>()
            val errors = store.updateSchedules("student", term, ScheduleKind.entries) { kind ->
                queries += kind
                if (kind == failed) throw failure
                emptyList()
            }
            assertEquals(ScheduleKind.entries, queries)
            assertEquals(mapOf(failed to failure), errors)
            assertEquals(failed, store.load("student").events.single().kind)
        }
    }

    @Test fun cancellingDuringCoursesPreventsAnExamRequest() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        val sync = launch {
            store.updateSchedules("student", term, ScheduleKind.entries) { kind ->
                assertEquals(ScheduleKind.Course, kind)
                cancel()
                throw IOException("Interrupted")
            }
        }
        sync.join()
        assertTrue(sync.isCancelled)
        assertTrue(store.savedTerms("student").isEmpty())
    }

    @Test fun queryFailuresKeepThePreviousSnapshotAndOriginalError() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        store.replace("student", term, ScheduleKind.Course, listOf(course))
        for (error in listOf(CampusSignInException("Session expired"), EamsServerException(502))) {
            val result = runCatching { store.updateSchedule("student", term, ScheduleKind.Course) { throw error } }
            assertSame(error, result.exceptionOrNull())
            assertEquals(listOf(course), store.load("student").events)
        }
    }

    @Test fun cancelledQueryCannotCommitItsResult() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        store.replace("first", term, ScheduleKind.Course, listOf(course))
        val sync = launch {
            store.updateSchedule("first", term, ScheduleKind.Course) {
                cancel()
                emptyList()
            }
        }
        sync.join()
        assertTrue(sync.isCancelled)
        assertEquals(listOf(course), store.load("first").events)
    }

    @Test fun rejectedReplacementDoesNotAffectEitherSnapshot() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        store.replace("student", term, ScheduleKind.Course, listOf(course))
        val result = runCatching { store.updateSchedule("student", term, ScheduleKind.Course) { listOf(exam) } }
        assertTrue(result.exceptionOrNull() is ScheduleSaveException)
        assertEquals(listOf(course), store.load("student").events)
    }
}
