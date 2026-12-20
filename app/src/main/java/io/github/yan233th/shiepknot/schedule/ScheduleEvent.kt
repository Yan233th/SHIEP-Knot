package io.github.yan233th.shiepknot.schedule

import java.time.LocalDate
import java.time.LocalTime

internal enum class ScheduleKind : SyncSource { Course, Exam }

/** One occurrence, in campus local time. The interval includes its start and excludes its end. */
internal data class ScheduleEvent(
    /** The term queried in EAMS, even for a make-up exam held in a later term. */
    val term: TermId,
    val kind: ScheduleKind,
    val title: String,
    val date: LocalDate,
    val start: LocalTime,
    val end: LocalTime,
    val location: String = "",
    val instructor: String = "",
) {
    init {
        require(title.isNotBlank() && end > start)
    }

    val periods: IntRange? = run {
        val first = periodTimes.indexOfFirst { start < it.second && end > it.first }
        if (first < 0) null else {
            val last = periodTimes.indexOfLast { start < it.second && end > it.first }
            first + 1..last + 1
        }
    }
}

private val periodTimes = bellSchedule.map { LocalTime.parse(it.start) to LocalTime.parse(it.end) }
