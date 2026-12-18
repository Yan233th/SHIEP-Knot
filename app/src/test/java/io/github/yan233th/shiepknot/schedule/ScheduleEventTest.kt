package io.github.yan233th.shiepknot.schedule

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScheduleEventTest {
    private fun periods(start: String, end: String) = ScheduleEvent(
        TermId("2026-2027", 1), ScheduleKind.Exam, "Exam", LocalDate.of(2026, 12, 4), LocalTime.parse(start), LocalTime.parse(end),
    ).periods

    @Test fun periodProjectionUsesTheClockIntervalWithoutCountingTouchingSlots() {
        assertEquals(1..2, periods("08:20", "09:55"))
        assertEquals(2..3, periods("09:05", "10:11"))
        assertNull(periods("09:05", "09:10"))
        assertNull(periods("20:35", "21:00"))
    }
}
