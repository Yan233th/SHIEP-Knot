package io.github.yan233th.shiepknot.schedule

import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RoomRepositoryTest {
    @get:Rule val files = TemporaryFolder()
    private val monday = LocalDate.of(2026, 9, 14)

    @Test fun managingCampusDataIsLocalAndClearsOnlyTheSelectedCategory() = runBlocking {
        val rooms = RoomRepository(files.root) { error("Unexpected download: $it") }
        assertTrue(rooms.usage().isEmpty())
        assertTrue(files.root.listFiles()!!.isEmpty())
        val data = files.newFolder("room-data-v1")
        val calendar = data.resolve("calendar").apply { mkdir() }
        calendar.resolve("index.json").writeText("123")
        calendar.resolve("2026-2027.json").writeText("45")
        val classroom = data.resolve("rooms").apply { mkdir() }
        classroom.resolve("inventory.json").writeText("1234")
        classroom.resolve("index.json").writeText("56")
        classroom.resolve("2026-2027").apply { mkdir() }.resolve("1.json").writeText("789")
        val schedules = CampusUsage(CampusData.Classrooms, 1, 9)
        assertEquals(listOf(CampusUsage(CampusData.Calendars, 1, 5), schedules), rooms.usage())
        rooms.clear(CampusData.Calendars)
        assertEquals(listOf(schedules), rooms.usage())
        assertEquals(1, rooms.calendarRevision.value)
        assertEquals(CampusWeek(null, null), rooms.cachedWeek(monday))
        rooms.clear(CampusData.Classrooms)
        assertTrue(rooms.usage().isEmpty())
        assertEquals(1, rooms.calendarRevision.value)
    }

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

    @Test fun cancellingALookupInterruptsTheDownloadAndReleasesTheRepository() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val requests = mutableListOf<String>()
        val rooms = RoomRepository(files.root) { path ->
            requests += path
            entered.complete(Unit)
            release.await()
            throw IOException("Unexpected completion")
        }
        val lookup = launch { rooms.load(monday) }
        try {
            withTimeout(5_000) {
                entered.await()
                lookup.cancelAndJoin()
                assertTrue(rooms.usage().isEmpty())
            }
        } finally {
            release.countDown()
        }
        assertEquals(listOf("calendar/index.json"), requests)
        assertTrue(files.root.listFiles()!!.isEmpty())
    }

    @Test fun cancelledTransfersDoNotDecodeLateBytesOrReportNetworkErrors() = runBlocking {
        for (fail in listOf(false, true)) {
            val lookup = launch {
                val rooms = RoomRepository(files.root) {
                    cancel()
                    if (fail) throw IOException("Interrupted")
                    byteArrayOf()
                }
                rooms.load(monday)
            }
            lookup.join()
            assertTrue(lookup.isCancelled)
            assertTrue(files.root.listFiles()!!.isEmpty())
        }
    }
}
