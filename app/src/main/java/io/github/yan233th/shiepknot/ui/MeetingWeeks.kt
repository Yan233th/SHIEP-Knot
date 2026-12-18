package io.github.yan233th.shiepknot.ui

import io.github.yan233th.shiepknot.schedule.ScheduleEvent
import io.github.yan233th.shiepknot.schedule.ScheduleKind
import io.github.yan233th.shiepknot.schedule.TeachingTerm

internal fun meetingWeeks(event: ScheduleEvent, allEvents: List<ScheduleEvent>, term: TeachingTerm): String? {
    if (event.kind != ScheduleKind.Course || event.term != term.id) return null
    val selectedWeek = term.week(event.date) ?: return null
    val weeks = sortedSetOf(selectedWeek)
    for (other in allEvents) {
        if (other.term == event.term && other.kind == event.kind && other.title == event.title &&
            other.date.dayOfWeek == event.date.dayOfWeek && other.start == event.start && other.end == event.end &&
            other.location == event.location && other.instructor == event.instructor) {
            term.week(other.date)?.let(weeks::add)
        }
    }

    val ranges = mutableListOf<IntRange>()
    var first = weeks.first()
    var last = first
    for (week in weeks.tailSet(first + 1)) {
        if (week != last + 1) {
            ranges += first..last
            first = week
        }
        last = week
    }
    ranges += first..last
    return ranges.joinToString(", ") { if (it.first == it.last) it.first.toString() else "${it.first}–${it.last}" }
}
