package io.github.yan233th.shiepknot.schedule

import io.github.yan233th.shiepknot.campus.CampusSignInException
import java.time.LocalDate
import java.time.LocalTime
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

    @Test fun successfulEmptySliceReplacesOnlyItsOwnCachedRecords() {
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
        assertEquals(listOf(exam), store.load("student"))
    }

    @Test fun separateQueryErrorsRemainDistinguishableAndLeaveTheCacheIntact() {
        val store = PersonalScheduleStore(files.root)
        store.replace("student", term, ScheduleKind.Course, listOf(course))
        val expired = CampusSignInException("Session expired")
        val unavailable = EamsServerException(502)
        val result = store.updateSchedule("student", term) {
            throw if (it == ScheduleKind.Course) expired else unavailable
        }
        assertSame(expired, result.courseError)
        assertSame(unavailable, result.examError)
        assertEquals(listOf(course), store.load("student"))
    }

    @Test fun rejectedCourseReplacementStillAllowsExamUpdate() {
        val store = PersonalScheduleStore(files.root)
        store.replace("student", term, ScheduleKind.Course, listOf(course))
        val result = store.updateSchedule("student", term) { listOf(exam) }
        assertTrue(result.courseError is ScheduleSaveException)
        assertNull(result.examError)
        assertEquals(listOf(course, exam), store.load("student"))
    }
}
