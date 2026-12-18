package io.github.yan233th.shiepknot.schedule

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class CampusWeekTest {
    private val autumn = TeachingTerm(TermId("2026-2027", 1), LocalDate.parse("2026-09-11"),
        LocalDate.parse("2026-09-14"), LocalDate.parse("2027-01-22"))
    private val spring = TeachingTerm(TermId("2026-2027", 2), LocalDate.parse("2027-02-26"),
        LocalDate.parse("2027-03-01"), LocalDate.parse("2027-07-09"))
    private val winter = autumn.end.plusDays(1)..spring.start.minusDays(1)
    private val calendar = AcademicCalendar(listOf(autumn, spring), mapOf(SchoolBreak.WINTER to winter))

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

    @Test fun selectedDayDecidesTheLabelButTheWholeWeekKeepsItsTerm() {
        val calendars = sequenceOf(calendar)
        assertEquals(CampusWeek(autumn, null), calendars.weekAt(autumn.end))
        assertEquals(CampusWeek(autumn, SchoolBreak.WINTER), calendars.weekAt(winter.start))
        assertEquals(CampusWeek(null, SchoolBreak.WINTER), calendars.weekAt(LocalDate.parse("2027-02-06")))
        assertEquals(CampusWeek(spring, SchoolBreak.WINTER), calendars.weekAt(winter.endInclusive))
        assertEquals(CampusWeek(spring, null), calendars.weekAt(spring.start))
        assertEquals(0, spring.week(spring.start))
    }

    @Test fun aGapNeedsBothBoundariesAndDoesNotImplyAVacationName() {
        val january = LocalDate.parse("2027-01-27")
        assertEquals(SchoolBreak.BETWEEN_TERMS, sequenceOf(calendar.copy(breaks = emptyMap())).weekAt(january).schoolBreak)
        val july = LocalDate.parse("2027-07-20")
        val next = AcademicCalendar(listOf(autumn.copy(start = autumn.start.plusYears(1),
            monday = autumn.monday.plusWeeks(52), end = autumn.end.plusYears(1))), emptyMap())
        assertEquals(CampusWeek(null, null), sequenceOf(calendar).weekAt(july))
        assertEquals(CampusWeek(null, null), sequenceOf(next).weekAt(july))
        assertEquals(SchoolBreak.BETWEEN_TERMS, sequenceOf(calendar, next).weekAt(july).schoolBreak)
    }

    @Test fun anExplicitSummerBreakCanExtendPastTheFinalTerm() {
        val summer = spring.end.plusDays(1)..LocalDate.parse("2027-08-29")
        val calendars = sequenceOf(calendar.copy(breaks = mapOf(SchoolBreak.SUMMER to summer)))
        assertEquals(SchoolBreak.SUMMER, calendars.weekAt(summer.start).schoolBreak)
        assertEquals(SchoolBreak.SUMMER, calendars.weekAt(summer.endInclusive).schoolBreak)
        assertEquals(CampusWeek(null, null), calendars.weekAt(summer.endInclusive.plusDays(1)))
    }
}
