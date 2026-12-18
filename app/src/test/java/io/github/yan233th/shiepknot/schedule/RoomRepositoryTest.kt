package io.github.yan233th.shiepknot.schedule

import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RoomRepositoryTest {
    @get:Rule val files = TemporaryFolder()
    private val monday = LocalDate.of(2026, 9, 14)

    @Test fun viewingUncachedWeeksDoesNotFetchOrWriteAnything() = runBlocking {
        val rooms = RoomRepository(files.root) { error("Unexpected download: $it") }
        for (week in listOf(monday, monday.plusWeeks(1), monday.minusYears(3))) {
            assertEquals(CampusWeek(null, null), rooms.cachedWeek(week))
        }
        assertTrue(files.root.listFiles()!!.isEmpty())
        assertEquals(0, rooms.calendarRevision.value)
    }

    @Test fun onlyUserRequestsTryToResolveAMissingCalendar() = runBlocking {
        val requests = mutableListOf<String>()
        val rooms = RoomRepository(files.root) {
            requests += it
            throw IOException("Offline")
        }
        assertTrue(runCatching { rooms.ensureTerm(monday) }.exceptionOrNull() is IOException)
        assertEquals(CampusWeek(null, null), rooms.cachedWeek(monday))
        assertTrue(runCatching { rooms.load(monday) }.exceptionOrNull() is IOException)
        assertEquals(listOf("calendar/index.json", "calendar/index.json"), requests)
        assertEquals(0, rooms.calendarRevision.value)
    }
}
