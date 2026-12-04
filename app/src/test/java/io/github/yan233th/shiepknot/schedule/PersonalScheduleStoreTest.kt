package io.github.yan233th.shiepknot.schedule

import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PersonalScheduleStoreTest {
    @get:Rule val files = TemporaryFolder()
    private val autumn = TermId("2026-2027", 1)
    private val spring = TermId("2026-2027", 2)
    private val course = ScheduleEvent(ScheduleKind.Course, "Test\n课", LocalDate.of(2026, 10, 1),
        LocalTime.of(8, 20), LocalTime.of(9, 5), "Room A")
    private val exam = course.copy(kind = ScheduleKind.Exam, date = course.date.plusMonths(2))

    @Test fun replacingOneTermAndKindPreservesTheOtherSnapshotsAndAccounts() {
        val store = PersonalScheduleStore(files.root)
        val nextCourse = course.copy(date = course.date.plusMonths(6))
        store.replace("first", autumn, ScheduleKind.Course, listOf(course))
        store.replace("first", autumn, ScheduleKind.Course, listOf(course))
        store.replace("first", autumn, ScheduleKind.Exam, listOf(exam))
        store.replace("first", spring, ScheduleKind.Course, listOf(nextCourse))
        store.replace("../second", autumn, ScheduleKind.Course, listOf(course))

        val reopened = PersonalScheduleStore(files.root)
        assertEquals(listOf(course, exam, nextCourse), reopened.load("first"))
        reopened.replace("first", autumn, ScheduleKind.Course, emptyList())
        assertEquals(listOf(exam, nextCourse), store.load("first"))
        assertEquals(listOf(course), store.load("../second"))
        assertEquals(emptyList<ScheduleEvent>(), store.load("other"))
    }

    @Test fun anIncompleteReplacementLeavesThePreviousSnapshotReadable() {
        val store = PersonalScheduleStore(files.root)
        store.replace("first", autumn, ScheduleKind.Course, listOf(course))
        assertThrows(IllegalArgumentException::class.java) {
            store.replace("first", autumn, ScheduleKind.Course, listOf(course.copy(title = "Another course"), exam))
        }
        assertEquals(listOf(course), store.load("first"))
    }

    @Test fun corruptDataIsDistinctFromAnEmptyTimetable() {
        val store = PersonalScheduleStore(files.root)
        store.replace("first", autumn, ScheduleKind.Exam, emptyList())
        assertEquals(emptyList<ScheduleEvent>(), store.load("first"))
        files.root.walk().single { it.extension == "events" }.writeBytes(byteArrayOf(0))
        assertThrows(IOException::class.java) { store.load("first") }
    }
}
