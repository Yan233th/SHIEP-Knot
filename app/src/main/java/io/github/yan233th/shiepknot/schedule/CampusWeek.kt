package io.github.yan233th.shiepknot.schedule

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

internal fun LocalDate.weekStart(): LocalDate =
    with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

internal enum class SchoolBreak { WINTER, SUMMER, BETWEEN_TERMS }

// A week can contain both the last teaching day and the first day of a break.
internal data class CampusWeek(val term: TeachingTerm?, val schoolBreak: SchoolBreak?)

internal data class AcademicCalendar(
    val terms: List<TeachingTerm>,
    val breaks: Map<SchoolBreak, ClosedRange<LocalDate>>,
)

internal fun Sequence<AcademicCalendar>.weekAt(date: LocalDate): CampusWeek {
    val monday = date.weekStart()
    var term: TeachingTerm? = null
    var before = false
    var after = false
    for (calendar in this) {
        term = term ?: calendar.terms.find { it.weekInView(monday) != null }
        if (term?.week(date) != null) return CampusWeek(term, null)
        val vacation = calendar.breaks.entries.find { date in it.value }
        if (vacation != null) return CampusWeek(term, vacation.key)
        before = before || calendar.terms.any { it.end < date }
        after = after || calendar.terms.any { it.start > date }
        if (before && after) return CampusWeek(term, SchoolBreak.BETWEEN_TERMS)
    }
    return CampusWeek(term, null)
}
