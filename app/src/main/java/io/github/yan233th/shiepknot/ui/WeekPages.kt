package io.github.yan233th.shiepknot.ui

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Stable page numbers for Monday-based weeks, independent of today's date and cached terms. */
internal object WeekPages {
    private val firstMonday = LocalDate.of(1, 1, 1)
    val count = indexOf(LocalDate.of(9999, 12, 31)) + 1

    fun indexOf(date: LocalDate): Int = ChronoUnit.WEEKS.between(firstMonday, date).toInt()

    fun monday(page: Int): LocalDate = firstMonday.plusWeeks(page.toLong())
}
