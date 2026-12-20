package io.github.yan233th.shiepknot.schedule

import java.io.DataOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test fun syncSummaryUsesOnlyTheSelectedAccountsSourceTermAndSnapshotTimes() {
        val store = PersonalScheduleStore(files.root)
        assertEquals(emptyMap<ScheduleKind, SavedPart>(), store.savedParts("first", autumn))
        assertEquals(0, files.root.listFiles()!!.size)
        store.replace("first", autumn, ScheduleKind.Course, listOf(course, course.copy(date = course.date.plusWeeks(1))))
        val file = files.root.walk().single { it.extension == "events" }
        val synced = Instant.parse("2026-10-01T09:00:00Z")
        file.setLastModified(synced.toEpochMilli())
        store.replace("first", autumn, ScheduleKind.Exam, listOf(exam.copy(date = LocalDate.of(2027, 3, 15))))
        store.replace("first", spring, ScheduleKind.Exam, emptyList())
        store.replace("second", autumn, ScheduleKind.Exam, emptyList())
        val parts = store.savedParts("first", autumn)
        assertEquals(SavedPart(1, synced), parts[ScheduleKind.Course])
        assertEquals(1, parts.getValue(ScheduleKind.Exam).count)
        assertEquals(0, store.savedParts("first", spring).getValue(ScheduleKind.Exam).count)
        file.writeBytes(byteArrayOf(0))
        assertNull(store.savedParts("first", autumn).getValue(ScheduleKind.Course).count)
        store.removeTerm("first", autumn)
        assertEquals(emptyMap<ScheduleKind, SavedPart>(), store.savedParts("first", autumn))
    }

    @Test fun managingSnapshotsCountsCoursesAndUsesTheSourceTermForDeferredExams() {
        val store = PersonalScheduleStore(files.root)
        store.replace("first", autumn, ScheduleKind.Course, listOf(course, course.copy(date = course.date.plusWeeks(1))))
        store.replace("first", autumn, ScheduleKind.Exam, listOf(exam.copy(date = LocalDate.of(2027, 3, 15))))
        store.replace("first", spring, ScheduleKind.Exam, emptyList())
        store.replace("second", autumn, ScheduleKind.Course, listOf(course))
        val emptySpring = SavedTerm(spring, mapOf(ScheduleKind.Exam to 0))
        val fullAutumn = SavedTerm(autumn, mapOf(ScheduleKind.Course to 1, ScheduleKind.Exam to 1))
        assertEquals(listOf(emptySpring, fullAutumn), store.savedTerms("first"))
        store.removeTerm("first", autumn)
        assertEquals(listOf(emptySpring), store.savedTerms("first"))
        assertEquals(listOf(course), store.load("second").events)
        assertEquals(true, store.hasOtherSchedules("first"))
        store.removeOtherSchedules("first")
        assertEquals(false, store.hasOtherSchedules("first"))
        assertEquals(listOf(emptySpring), store.savedTerms("first"))
        assertEquals(emptyList<ScheduleEvent>(), store.load("second").events)
    }

    @Test fun removingAnAccountLeavesOtherAccountsManageableWithoutSigningBackIn() {
        val store = PersonalScheduleStore(files.root)
        store.replace("first", autumn, ScheduleKind.Course, listOf(course))
        store.replace("second", autumn, ScheduleKind.Exam, listOf(exam))
        store.removeAccount("first")
        assertEquals(emptyList<ScheduleEvent>(), store.load("first").events)
        assertEquals(listOf(exam), store.load("second").events)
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
        assertEquals(listOf(course, exam, nextCourse), reopened.load("first").events)
        reopened.replace("first", autumn, ScheduleKind.Course, emptyList())
        assertEquals(listOf(exam, nextCourse), store.load("first").events)
        assertEquals(listOf(course), store.load("../second").events)
        assertEquals(emptyList<ScheduleEvent>(), store.load("other").events)
    }

    @Test fun aDeferredExamKeepsItsSourceTermWhenItFallsInSpring() {
        val store = PersonalScheduleStore(files.root)
        val deferred = exam.copy(date = LocalDate.of(2027, 3, 15))
        store.replace("first", autumn, ScheduleKind.Exam, listOf(deferred))
        store.replace("first", spring, ScheduleKind.Exam, emptyList())
        assertEquals(deferred, store.load("first").events.single())
        assertThrows(IllegalArgumentException::class.java) {
            store.replace("first", spring, ScheduleKind.Exam, listOf(deferred))
        }
        assertEquals(deferred, store.load("first").events.single())
    }

    @Test fun anIncompleteReplacementLeavesThePreviousSnapshotReadable() {
        val store = PersonalScheduleStore(files.root)
        store.replace("first", autumn, ScheduleKind.Course, listOf(course))
        assertThrows(IllegalArgumentException::class.java) {
            store.replace("first", autumn, ScheduleKind.Course, listOf(course.copy(title = "Another course"), exam))
        }
        assertEquals(listOf(course), store.load("first").events)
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
        assertEquals(listOf(course.copy(instructor = "")), store.load("first").events)
        store.replace("first", autumn, ScheduleKind.Course, listOf(course))
        assertEquals(listOf(course), store.load("first").events)
    }

    @Test fun corruptDataIsDistinctFromAnEmptyTimetable() {
        val store = PersonalScheduleStore(files.root)
        store.replace("first", autumn, ScheduleKind.Exam, emptyList())
        assertEquals(SavedSchedule(emptyList(), incomplete = false), store.load("first"))
        files.root.walk().single { it.extension == "events" }.writeBytes(byteArrayOf(0))
        assertEquals(SavedSchedule(emptyList(), incomplete = true), store.load("first"))
        assertEquals(listOf(SavedTerm(autumn, mapOf(ScheduleKind.Exam to null))), store.savedTerms("first"))
        store.removeTerm("first", autumn)
        assertEquals(emptyList<SavedTerm>(), store.savedTerms("first"))
    }

    @Test fun damagedExamsLeaveCoursesFromBothTermsVisibleUntilRepaired() {
        val store = PersonalScheduleStore(files.root)
        val next = course.copy(term = spring, date = course.date.plusMonths(6))
        store.replace("first", autumn, ScheduleKind.Exam, listOf(exam))
        val broken = files.root.walk().single { it.extension == "events" }
        broken.writeBytes(broken.readBytes().dropLast(1).toByteArray())
        store.replace("first", autumn, ScheduleKind.Course, listOf(course))
        store.replace("first", spring, ScheduleKind.Course, listOf(next))

        assertEquals(SavedSchedule(listOf(course, next), incomplete = true), store.load("first"))
        assertEquals(listOf(
            SavedTerm(spring, mapOf(ScheduleKind.Course to 1)),
            SavedTerm(autumn, mapOf(ScheduleKind.Course to 1, ScheduleKind.Exam to null)),
        ), store.savedTerms("first"))
        store.replace("first", autumn, ScheduleKind.Exam, listOf(exam))
        assertEquals(SavedSchedule(listOf(course, exam, next), incomplete = false), store.load("first"))
    }
}
