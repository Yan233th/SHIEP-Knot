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
import org.junit.Assert.assertNull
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

    @Test fun successfulEmptySliceReplacesOnlyItsOwnCachedRecords() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        store.replace("student", term, ScheduleKind.Course, listOf(course))
        store.replace("student", term, ScheduleKind.Exam, listOf(exam))
        val unavailable = EamsServerException(503)
        val result = store.updateSchedule("student", term) { kind ->
            if (kind == ScheduleKind.Exam) throw unavailable
            emptyList()
        }
        assertNull(result.courseError)
        assertSame(unavailable, result.examError)
        assertEquals(listOf(exam), store.load("student").events)
    }

    @Test fun separateQueryErrorsRemainDistinguishableAndLeaveTheCacheIntact() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        store.replace("student", term, ScheduleKind.Course, listOf(course))
        val expired = CampusSignInException("Session expired")
        val unavailable = EamsServerException(502)
        val result = store.updateSchedule("student", term) {
            throw if (it == ScheduleKind.Course) expired else unavailable
        }
        assertSame(expired, result.courseError)
        assertSame(unavailable, result.examError)
        assertEquals(listOf(course), store.load("student").events)
    }

    @Test fun cancelledQueryCannotCommitItsResultOrStartAnotherRequest() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        store.replace("first", term, ScheduleKind.Course, listOf(course))
        store.replace("second", term, ScheduleKind.Exam, listOf(exam))
        val requests = mutableListOf<ScheduleKind>()
        val sync = launch {
            store.updateSchedule("first", term) { kind ->
                requests += kind
                cancel()
                emptyList()
            }
        }
        sync.join()
        assertTrue(sync.isCancelled)
        assertEquals(listOf(ScheduleKind.Course), requests)
        assertEquals(listOf(course), store.load("first").events)
        assertEquals(listOf(exam), store.load("second").events)
    }

    @Test fun rejectedCourseReplacementStillAllowsExamUpdate() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        store.replace("student", term, ScheduleKind.Course, listOf(course))
        val result = store.updateSchedule("student", term) { listOf(exam) }
        assertTrue(result.courseError is ScheduleSaveException)
        assertNull(result.examError)
        assertEquals(listOf(course, exam), store.load("student").events)
    }
}
