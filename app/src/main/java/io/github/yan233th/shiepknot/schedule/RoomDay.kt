package io.github.yan233th.shiepknot.schedule

import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal sealed interface RoomDay {
    data class Available(val week: Int, val rooms: List<DailyRoom>) : RoomDay
    data object OutsideTerm : RoomDay
    data object Unpublished : RoomDay
}

internal data class DailyRoom(val campus: String, val name: String, val free: List<IntRange>?) {
    val isLab: Boolean get() = "实验室" in name || "机房" in name

    fun isFree(periods: IntRange): Boolean = !periods.isEmpty() &&
        free.orEmpty().any { periods.first in it && periods.last in it }
}

internal data class RoomId(val campus: String, val name: String)
internal data class TermId(val year: String, val number: Int)

internal data class TeachingTerm(val id: TermId, val start: LocalDate, val monday: LocalDate, val end: LocalDate) {
    fun weekInView(firstDay: LocalDate): Int? = week(firstDay) ?: week(firstDay.plusDays(6))

    fun week(date: LocalDate): Int? = when {
        date < start || date > end -> null
        date < monday -> 0
        else -> 1 + (ChronoUnit.DAYS.between(monday, date) / 7).toInt()
    }
}

internal data class RoomMeeting(val weekday: Int, val periods: IntRange, val weeks: Set<Int>)

internal class TermRooms(
    val term: TeachingTerm,
    inventory: Set<RoomId>,
    private val schedule: Map<RoomId, List<RoomMeeting>>,
) {
    private val rooms = (inventory + schedule.keys).sortedWith(compareBy(RoomId::campus, RoomId::name))

    fun day(date: LocalDate): RoomDay {
        val week = term.week(date) ?: return RoomDay.OutsideTerm
        if (week == 0) return RoomDay.Unpublished
        return RoomDay.Available(week, rooms.map { room ->
            val free = schedule[room]?.let { meetings ->
                val busy = BooleanArray(bellSchedule.size + 1)
                for (meeting in meetings) {
                    if (meeting.weekday == date.dayOfWeek.value && week in meeting.weeks) {
                        for (period in meeting.periods) busy[period] = true
                    }
                }
                buildList {
                    var period = 1
                    while (period < busy.size) {
                        if (busy[period]) {
                            period++
                        } else {
                            val first = period++
                            while (period < busy.size && !busy[period]) period++
                            add(first until period)
                        }
                    }
                }
            }
            DailyRoom(room.campus, room.name, free)
        })
    }
}
