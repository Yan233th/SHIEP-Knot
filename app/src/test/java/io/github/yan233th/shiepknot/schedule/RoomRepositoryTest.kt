package io.github.yan233th.shiepknot.schedule

import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RoomRepositoryTest {
    @get:Rule val files = TemporaryFolder()
    private val monday = LocalDate.of(2026, 9, 14)
    private val term = TermId("2026-2027", 1)
    private val calendarPaths = listOf("calendar/index.json", "calendar/2026-2027.json")
    private val roomPaths = listOf("rooms/index.json", "rooms/inventory.json", "rooms/2026-2027/1.json")
    private val requests = mutableListOf<String>()
    private var weekOne = monday
    private var published = true
    private var broken = false

    private fun fixture(beforeFetch: (String) -> Unit = {}) = RoomRepository(files.root) { path ->
        requests += path
        beforeFetch(path)
        val id = """"academicYear":"2026-2027","termNumber":1"""
        val room = """"campus":"Campus","name":"101""""
        val body = when (path) {
            calendarPaths[0] -> """"academicYears":["2026-2027"]"""
            calendarPaths[1] -> """"academicYear":"2026-2027","terms":[
                {"number":1,"week0StartDate":"${weekOne.minusDays(2)}","week1Monday":"$weekOne","endDate":"2027-01-22"},
                {"number":2,"week0StartDate":"2027-02-26","week1Monday":"2027-03-01","endDate":"2027-07-09"}]"""
            roomPaths[0] -> if (published) """"terms":[{$id}]""" else """"terms":[]"""
            roomPaths[1] -> """"rooms":[{$room,"terms":[{$id}]}]"""
            roomPaths[2] -> if (broken) id else """$id,"rooms":[{$room,"meetings":[
                {"weekday":1,"startPeriod":1,"endPeriod":2,"weeks":[1]}]}]"""
            else -> error("Unexpected download: $path")
        }
        """{"schemaVersion":1,$body}""".toByteArray()
    }

    @Test fun syncAllResolvesTheCalendarOnceAndFinishesRowsIndependently() = runBlocking {
        val sync = ScheduleSync()
        val imports = mutableListOf<ScheduleKind>()
        sync.submit(SyncAction.All, monday) { _, _ ->
            assertEquals(syncSources.associateWith { monday }, sync.state.value.active)
            val result = sync.syncAll(fixture(), monday) { target, kind ->
                assertEquals(term, target.id)
                val state = sync.state.value
                assertFalse(CampusData.Calendars in state.active)
                assertTrue(kind in state.active)
                if (kind == ScheduleKind.Exam) {
                    assertFalse(ScheduleKind.Course in state.active)
                    assertFalse(state.canStart(ScheduleKind.Course))
                }
                imports += kind
                true
            }
            assertEquals(syncSources.toSet(), result)
            assertTrue(sync.state.value.active.isEmpty())
            assertFalse(sync.state.value.canStart(SyncAction.All))
        }
        assertEquals(calendarPaths + roomPaths, requests)
        assertEquals(ScheduleKind.entries, imports)
        assertFalse(sync.state.value.syncing)
    }

    @Test fun syncAllUsesAnOlderTermAfterCalendarFailureWithoutFetchingItAgain() = runBlocking {
        val sync = ScheduleSync()
        val offline = fixture { if (it == calendarPaths.first()) throw IOException("Offline") }
        assertTrue(sync.syncAll(offline, monday) { _, _ -> error("No term for import") }.isEmpty())
        assertEquals(listOf(calendarPaths.first()), requests)
        fixture().refreshCalendar(monday)
        requests.clear()
        val synced = sync.syncAll(offline, monday) { target, kind ->
            assertEquals(term, target.id)
            kind == ScheduleKind.Exam
        }
        assertEquals(listOf(calendarPaths.first()) + roomPaths, requests)
        assertEquals(setOf(CampusData.Classrooms, ScheduleKind.Exam), synced)
    }

    @Test fun aFullImportKeepsOnlyTheFailedPartOfTheOldSchedule() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        for (failed in ScheduleKind.entries) {
            for (kind in ScheduleKind.entries) {
                val event = ScheduleEvent(term, kind, "Test", monday, LocalTime.of(8, 0), LocalTime.of(9, 0))
                store.replace("student", term, kind, listOf(event))
            }
            val result = ScheduleSync().syncAll(fixture(), monday) { target, kind ->
                store.updateSchedule("student", target.id, kind) {
                    if (kind == failed) throw EamsServerException(500)
                    emptyList()
                }
                true
            }
            assertEquals(syncSources.toSet() - failed, result)
            assertEquals(failed, store.load("student").events.single().kind)
        }
    }

    @Test fun cancellingDuringCoursesPreventsAnExamRequest() = runBlocking {
        val sync = ScheduleSync()
        val queries = mutableListOf<ScheduleKind>()
        val result = sync.syncAll(fixture(), monday) { _, kind ->
            queries += kind
            sync.cancelImport()
            throw IOException("Interrupted")
        }
        assertEquals(listOf(ScheduleKind.Course), queries)
        assertEquals(CampusData.entries.toSet(), result)
    }

    @Test fun aFailedClassroomDownloadDoesNotBlockCoursesAndExams() = runBlocking {
        val sync = ScheduleSync()
        broken = true
        val synced = sync.syncAll(fixture(), monday) { _, _ -> true }
        assertEquals(setOf(CampusData.Calendars, ScheduleKind.Course, ScheduleKind.Exam), synced)
    }

    @Test fun aFailedSignInLeavesBothPublicDownloadsIntact() = runBlocking {
        val sync = ScheduleSync()
        val synced = sync.syncAll(fixture(), monday) { _, _ -> throw IOException("Sign-in failed") }
        assertEquals(CampusData.entries.toSet(), synced)
        assertEquals(calendarPaths + roomPaths, requests)
    }

    @Test fun changingAccountsWhileWaitingForTheCalendarCancelsOnlyTheImport() = runBlocking {
        val sync = ScheduleSync()
        val entered = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val rooms = fixture {
            if (it == calendarPaths.first()) {
                entered.complete(Unit)
                release.await()
            }
        }
        val cancel = launch {
            try {
                withTimeout(5_000) { entered.await() }
                sync.cancelImport()
            } finally {
                release.countDown()
            }
        }
        val synced = sync.syncAll(rooms, monday) { _, _ -> error("Unexpected login") }
        cancel.join()
        assertEquals(CampusData.entries.toSet(), synced)
        assertEquals(calendarPaths + roomPaths, requests)
    }

    @Test fun refreshesOnlyTheRequestedDataAndReusesCalendarAndClassrooms() = runBlocking {
        val rooms = fixture()
        assertNull(rooms.classroomUpdatedAt(term))
        assertTrue(rooms.refreshCalendar(monday))
        assertEquals(calendarPaths, requests)
        requests.clear()
        val teaching = rooms.ensureTerm(monday)!!
        assertTrue(rooms.refreshClassrooms(teaching))
        assertNotNull(rooms.classroomUpdatedAt(term))
        assertEquals(roomPaths, requests)
        requests.clear()
        fun RoomDay.free() = (this as RoomDay.Available).rooms.single().isFree(1..2)
        assertFalse(rooms.load(monday).free())
        assertTrue(rooms.load(monday.plusWeeks(1)).free())
        assertTrue(fixture().load(monday.plusWeeks(1)).free())
        assertTrue(requests.isEmpty())
        rooms.load(monday, refresh = true)
        assertEquals(roomPaths, requests)
        requests.clear()
        weekOne = monday.minusWeeks(1)
        assertTrue(rooms.refreshCalendar(monday))
        assertTrue(rooms.load(monday).free())
        assertEquals(calendarPaths, requests)
    }

    @Test fun lazyLookupFetchesMissingDataAndFailedRefreshKeepsThePreviousSnapshot() = runBlocking {
        val rooms = fixture()
        val original = rooms.load(monday)
        assertEquals(calendarPaths + roomPaths, requests)
        val saved = rooms.classroomUpdatedAt(term)
        requests.clear()
        broken = true
        assertTrue(runCatching { rooms.refreshClassrooms(rooms.ensureTerm(monday)!!) }.exceptionOrNull() is IOException)
        assertEquals(saved, rooms.classroomUpdatedAt(term))
        assertEquals(original, fixture().load(monday))
        assertEquals(roomPaths, requests)
        rooms.clear(CampusData.Classrooms)
        assertNull(rooms.classroomUpdatedAt(term))
    }

    @Test fun unpublishedSemesterDoesNotDownloadInventoryOrClaimSuccess() = runBlocking {
        val rooms = fixture()
        published = false
        assertFalse(rooms.refreshClassrooms(rooms.ensureTerm(monday)!!))
        assertEquals(calendarPaths + roomPaths.first(), requests)
        assertNull(rooms.classroomUpdatedAt(term))
    }

    @Test fun refreshingAnUncachedWeekSpanningSeptemberTargetsTheNewAcademicYear() = runBlocking {
        val rooms = fixture()
        weekOne = LocalDate.of(2026, 9, 7)
        val august = weekOne.minusWeeks(1)
        assertTrue(rooms.refreshCalendar(august))
        assertEquals(calendarPaths, requests)
        assertEquals(term, rooms.cachedWeek(august).term?.id)
    }

    @Test fun refreshingAnUnpublishedYearDoesNotRefreshThePreviousOne() = runBlocking {
        val rooms = fixture()
        assertFalse(rooms.refreshCalendar(monday.plusWeeks(52)))
        assertEquals(listOf(calendarPaths.first()), requests)
    }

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
