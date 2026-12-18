package io.github.yan233th.shiepknot.ui

import io.github.yan233th.shiepknot.schedule.ScheduleEvent
import io.github.yan233th.shiepknot.schedule.ScheduleKind
import io.github.yan233th.shiepknot.schedule.TeachingTerm
import io.github.yan233th.shiepknot.schedule.TermId
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MeetingWeeksTest {
    private val monday = LocalDate.of(2024, 9, 2)
    private val term = TeachingTerm(TermId("2024-2025", 1), monday.minusDays(2), monday, monday.plusWeeks(8).minusDays(1))
    private val course = ScheduleEvent(term.id, ScheduleKind.Course, "Course (1234567.01)", monday,
        LocalTime.of(8, 20), LocalTime.of(9, 55), "Room A", "Instructor A")
    private fun week(n: Int) = course.copy(date = monday.plusWeeks(n.toLong() - 1))

    @Test fun onlyExactMeetingOccurrencesContributeToTheWeekRanges() {
        val changed = week(4)
        val events = listOf(week(8), week(2), week(6), week(1), week(3), week(8),
            changed.copy(title = "Course (1234567.02)"), changed.copy(location = "Room B"),
            changed.copy(instructor = "Instructor B"), changed.copy(date = changed.date.plusDays(1)),
            changed.copy(start = changed.start.plusMinutes(5)), changed.copy(end = changed.end.plusMinutes(5)),
            changed.copy(kind = ScheduleKind.Exam), week(9), week(5).copy(term = TermId("2023-2024", 2)))
        assertEquals("1–3, 6, 8", meetingWeeks(course, events, term))
    }

    @Test fun aSingleCourseHasOneWeekAndExamsOrDatesOutsideTheTermHaveNoWeekPattern() {
        assertEquals("8", meetingWeeks(week(8), listOf(week(8)), term))
        assertNull(meetingWeeks(course.copy(kind = ScheduleKind.Exam), listOf(course), term))
        assertNull(meetingWeeks(week(9), listOf(course), term))
    }
}
