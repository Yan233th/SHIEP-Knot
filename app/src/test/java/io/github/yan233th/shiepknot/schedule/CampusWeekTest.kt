package io.github.yan233th.shiepknot.schedule

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class CampusWeekTest {
    @Test fun weekChangesOnMonday() {
        val sunday = LocalDate.parse("2026-11-29")
        val monday = sunday.plusDays(1)
        assertEquals(LocalDate.parse("2026-11-23"), sunday.weekStart())
        assertEquals(monday, monday.weekStart())
    }

    @Test fun newYearCanBelongToThePreviousDecembersWeek() {
        val start = LocalDate.parse("2027-01-01").weekStart()
        assertEquals(LocalDate.parse("2026-12-28"), start)
        assertEquals(LocalDate.parse("2027-01-03"), start.plusDays(6))
    }
}
