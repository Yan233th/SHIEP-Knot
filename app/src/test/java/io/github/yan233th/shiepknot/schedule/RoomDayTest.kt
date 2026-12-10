package io.github.yan233th.shiepknot.schedule

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class RoomDayTest {
    private val monday = LocalDate.of(2026, 9, 14)
    private val term = TeachingTerm(TermId("2026-2027", 1), monday.minusDays(3), monday, monday.plusDays(130))
    private val lingang = RoomId("临港校区", "101")
    private val yangpu = RoomId("杨浦校区", "101")
    private val inventoryOnly = RoomId("临港校区", "三教501")
    private val data = TermRooms(term, setOf(inventoryOnly, lingang, yangpu), mapOf(
        lingang to listOf(RoomMeeting(1, 2..4, setOf(1, 3)), RoomMeeting(1, 4..5, setOf(1))),
        yangpu to listOf(RoomMeeting(1, 1..13, setOf(1))),
    ))

    @Test fun weekNumbersRespectBothTermBoundaries() {
        assertNull(term.week(term.start.minusDays(1)))
        assertEquals(0, term.weekInView(monday.minusWeeks(1)))
        assertNull(term.weekInView(monday.minusWeeks(2)))
        assertEquals(0, term.week(term.start))
        assertEquals(0, term.week(monday.minusDays(1)))
        assertEquals(1, term.week(monday))
        assertEquals(1, term.week(monday.plusDays(6)))
        assertEquals(2, term.week(monday.plusDays(7)))
        assertEquals(19, term.week(term.end))
        assertNull(term.week(term.end.plusDays(1)))
        assertEquals(RoomDay.Unpublished, data.day(term.start))
        assertEquals(RoomDay.OutsideTerm, data.day(term.end.plusDays(1)))
    }

    @Test fun onlyRoomsWithPublishedMeetingsYieldFreePeriods() {
        val rooms = (data.day(monday) as RoomDay.Available).rooms
        val first = rooms.single { it.campus == lingang.campus && it.name == lingang.name }
        assertEquals(listOf(1..1, 6..13), first.free)
        assertTrue(first.isFree(6..9))
        assertFalse(first.isFree(1..6))
        assertFalse(first.isFree(IntRange.EMPTY))
        assertEquals(emptyList<IntRange>(), rooms.single { it.campus == yangpu.campus }.free)
        assertNull(rooms.single { it.name == inventoryOnly.name }.free)
        assertFalse(rooms.single { it.name == inventoryOnly.name }.isFree(1..1))
    }

    @Test fun labFilterUsesOnlyExplicitRoomNames() {
        fun room(name: String) = DailyRoom("临港校区", name, null)
        assertTrue(room("电计楼B101(虚拟仿真实验室)").isLab)
        assertTrue(room("一教101第一机房").isLab)
        assertFalse(room("一教101").isLab)
        assertFalse(room("电计楼B101").isLab)
    }

    @Test fun weekdayAndExplicitTeachingWeeksSelectMeetings() {
        fun free(date: LocalDate) = (data.day(date) as RoomDay.Available).rooms
            .single { it.campus == lingang.campus && it.name == lingang.name }.free
        assertEquals(listOf(1..13), free(monday.plusDays(1)))
        assertEquals(listOf(1..13), free(monday.plusWeeks(1)))
        assertEquals(listOf(1..1, 5..13), free(monday.plusWeeks(2)))
    }
}
