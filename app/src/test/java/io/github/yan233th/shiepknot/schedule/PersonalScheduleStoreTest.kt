package io.github.yan233th.shiepknot.schedule

import java.io.DataOutputStream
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
    private val course = ScheduleEvent(autumn, ScheduleKind.Course, "Test\n课", LocalDate.of(2026, 10, 1),
        LocalTime.of(8, 20), LocalTime.of(9, 5), "Room A", "Instructor A, Instructor B")
    private val exam = course.copy(kind = ScheduleKind.Exam, date = course.date.plusMonths(2), instructor = "")

    @Test fun managingSnapshotsCountsCoursesAndUsesTheSourceTermForDeferredExams() {
        val store = PersonalScheduleStore(files.root)
        store.replace("first", autumn, ScheduleKind.Course, listOf(course, course.copy(date = course.date.plusWeeks(1))))
        store.replace("first", autumn, ScheduleKind.Exam, listOf(exam.copy(date = LocalDate.of(2027, 3, 15))))
        store.replace("first", spring, ScheduleKind.Exam, emptyList())
        store.replace("second", autumn, ScheduleKind.Course, listOf(course))
        assertEquals(listOf(SavedTerm(spring, null, 0), SavedTerm(autumn, 1, 1)), store.savedTerms("first"))
        store.removeTerm("first", autumn)
        assertEquals(listOf(SavedTerm(spring, null, 0)), store.savedTerms("first"))
        assertEquals(listOf(course), store.load("second"))
        assertEquals(true, store.hasOtherSchedules("first"))
        store.removeOtherSchedules("first")
        assertEquals(false, store.hasOtherSchedules("first"))
        assertEquals(listOf(SavedTerm(spring, null, 0)), store.savedTerms("first"))
        assertEquals(emptyList<ScheduleEvent>(), store.load("second"))
    }

    @Test fun removingAnAccountLeavesOtherAccountsManageableWithoutSigningBackIn() {
        val store = PersonalScheduleStore(files.root)
        store.replace("first", autumn, ScheduleKind.Course, listOf(course))
        store.replace("second", autumn, ScheduleKind.Exam, listOf(exam))
        store.removeAccount("first")
        assertEquals(emptyList<ScheduleEvent>(), store.load("first"))
        assertEquals(listOf(exam), store.load("second"))
        assertEquals(true, store.hasOtherSchedules(""))
        store.removeOtherSchedules("")
        assertEquals(false, store.hasOtherSchedules(""))
    }

    @Test fun replacingOneTermAndKindPreservesTheOtherSnapshotsAndAccounts() {
        val store = PersonalScheduleStore(files.root)
        val nextCourse = course.copy(term = spring, date = course.date.plusMonths(6))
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

    @Test fun aDeferredExamKeepsItsSourceTermWhenItFallsInSpring() {
        val store = PersonalScheduleStore(files.root)
        val deferred = exam.copy(date = LocalDate.of(2027, 3, 15))
        store.replace("first", autumn, ScheduleKind.Exam, listOf(deferred))
        store.replace("first", spring, ScheduleKind.Exam, emptyList())
        assertEquals(deferred, store.load("first").single())
        assertThrows(IllegalArgumentException::class.java) {
            store.replace("first", spring, ScheduleKind.Exam, listOf(deferred))
        }
        assertEquals(deferred, store.load("first").single())
    }

    @Test fun anIncompleteReplacementLeavesThePreviousSnapshotReadable() {
        val store = PersonalScheduleStore(files.root)
        store.replace("first", autumn, ScheduleKind.Course, listOf(course))
        assertThrows(IllegalArgumentException::class.java) {
            store.replace("first", autumn, ScheduleKind.Course, listOf(course.copy(title = "Another course"), exam))
        }
        assertEquals(listOf(course), store.load("first"))
    }

    @Test fun aLegacyCourseSurvivesUpgradeAndGainsItsInstructorOnResync() {
        val store = PersonalScheduleStore(files.root)
        store.replace("first", autumn, ScheduleKind.Course, emptyList())
        val file = files.root.walk().single { it.extension == "events" }
        DataOutputStream(file.outputStream()).use { output ->
            output.writeInt(1)
            output.writeLong(course.date.toEpochDay())
            output.writeLong(course.start.toNanoOfDay())
            output.writeLong(course.end.toNanoOfDay())
            output.writeUTF(course.title)
            output.writeUTF(course.location)
        }
        assertEquals(listOf(course.copy(instructor = "")), store.load("first"))
        store.replace("first", autumn, ScheduleKind.Course, listOf(course))
        assertEquals(listOf(course), store.load("first"))
    }

    @Test fun corruptDataIsDistinctFromAnEmptyTimetable() {
        val store = PersonalScheduleStore(files.root)
        store.replace("first", autumn, ScheduleKind.Exam, emptyList())
        assertEquals(emptyList<ScheduleEvent>(), store.load("first"))
        files.root.walk().single { it.extension == "events" }.writeBytes(byteArrayOf(0))
        assertThrows(IOException::class.java) { store.load("first") }
        assertEquals(listOf(SavedTerm(autumn, null, null)), store.savedTerms("first"))
        store.removeTerm("first", autumn)
        assertEquals(emptyList<SavedTerm>(), store.savedTerms("first"))
    }
}
