package io.github.yan233th.shiepknot.ui

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class WeekPagesTest {
    @Test fun aWeekCrossingNewYearEndsOnSunday() {
        val monday = LocalDate.of(2026, 12, 28)
        val page = WeekPages.indexOf(monday)
        assertEquals(monday, WeekPages.monday(page))
        assertEquals(page, WeekPages.indexOf(LocalDate.of(2027, 1, 3)))
        assertEquals(page + 1, WeekPages.indexOf(LocalDate.of(2027, 1, 4)))
    }

    @Test fun pagingPreservesTheChosenWeekdayAcrossLeapDay() {
        val date = LocalDate.of(2024, 2, 29)
        val page = WeekPages.indexOf(date)
        for (offset in listOf(-52, -1, 0, 1, 52)) {
            val monday = WeekPages.monday(page + offset)
            assertEquals(date.plusWeeks(offset.toLong()), monday.with(date.dayOfWeek))
        }
    }
}
