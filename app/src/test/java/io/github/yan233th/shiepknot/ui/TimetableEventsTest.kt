package io.github.yan233th.shiepknot.ui

import io.github.yan233th.shiepknot.schedule.ScheduleEvent
import io.github.yan233th.shiepknot.schedule.ScheduleKind
import io.github.yan233th.shiepknot.schedule.TermId
import io.github.yan233th.shiepknot.schedule.bellSchedule
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class TimetableEventsTest {
    @Test fun sectionCodesDoNotChangeTheDisplayedCourseName() {
        assertEquals("Materials (II)", timetableTitle("Materials (II) (1234567.01)"))
        assertEquals("Materials (II)", timetableTitle("Materials (II)(1234567.02)"))
        assertEquals("Seminar (2026)", timetableTitle("Seminar (2026)"))
    }

    @Test fun overlapsShareOneTargetAndEveryOtherPeriodKeepsItsOwnTarget() {
        val date = LocalDate.of(2026, 11, 30)
        fun event(name: String, first: Int, last: Int) = ScheduleEvent(
            TermId("2026-2027", 1), ScheduleKind.Course, name, date,
            LocalTime.parse(bellSchedule[first - 1].start), LocalTime.parse(bellSchedule[last - 1].end))
        val course = event("A", 2, 3)
        val exam = event("B", 3, 4).copy(kind = ScheduleKind.Exam)
        val meeting = event("C", 4, 5)
        val next = event("D", 6, 7)
        val beforeSchool = course.copy(start = LocalTime.of(7, 0), end = LocalTime.of(7, 30))
        val blocks = periodBlocks(listOf(next, exam, beforeSchool, meeting, course))
        assertEquals((1..bellSchedule.size).toList(), blocks.flatMap { it.periods })
        assertEquals(PeriodBlock(2..5, listOf(course, exam, meeting)), blocks[1])
        assertEquals(PeriodBlock(6..7, listOf(next)), blocks[2])
        assertEquals(listOf(1) + (8..bellSchedule.size), blocks.filter { it.events.isEmpty() }.map { it.periods.single() })
    }
}
