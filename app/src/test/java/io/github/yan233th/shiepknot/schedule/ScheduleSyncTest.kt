package io.github.yan233th.shiepknot.schedule

import io.github.yan233th.shiepknot.campus.CampusSignInException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ScheduleSyncTest {
    @get:Rule val files = TemporaryFolder()
    private val term = TermId("2026-2027", 1)
    private val course = ScheduleEvent(term, ScheduleKind.Course, "Test course", LocalDate.of(2026, 10, 1),
        LocalTime.of(8, 20), LocalTime.of(9, 5))
    private val exam = course.copy(kind = ScheduleKind.Exam, title = "Test exam")
    private val monday = LocalDate.of(2026, 9, 14)
    private val calendarTerm = TeachingTerm(term, monday.minusDays(1), monday, monday.plusWeeks(18))

    @Test fun examsJoiningDuringSignInReuseTheOwnerButKeepTheirOwnTerm() = runBlocking {
        val sync = ScheduleSync()
        val store = PersonalScheduleStore(files.root)
        val login = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val spring = calendarTerm.copy(id = TermId(term.year, 2), monday = monday.plusWeeks(24))
        val queries = mutableListOf<ScheduleKind>()
        var logins = 0
        val worker = launch {
            val importer = ScheduleImport("student", store) { _, owner ->
                logins++
                login.complete(Unit)
                release.await()
                val query: ScheduleQuery = { target, kind ->
                    owner.ensureActive()
                    queries += kind
                    listOf((if (kind == ScheduleKind.Course) course else exam).copy(term = target.id))
                }
                query
            }
            sync.submit(ScheduleKind.Course, monday) { action, date ->
                val target = if (date == monday) calendarTerm else spring
                assertTrue(importer.update(Proxy.NO_PROXY, target, listOf(action as ScheduleKind)).isEmpty())
            }
        }
        try {
            withTimeout(5_000) { login.await() }
            sync.submit(ScheduleKind.Exam, spring.monday) { _, _ -> error("Second worker") }
            sync.submit(ScheduleKind.Course, spring.monday) { _, _ -> error("Duplicate course query") }
            sync.submit(SyncAction.All, monday) { _, _ -> error("Conflicting full sync") }
            assertEquals(monday, sync.state.value.active[ScheduleKind.Course])
            assertEquals(spring.monday, sync.state.value.active[ScheduleKind.Exam])
            sync.submit(CampusData.Calendars, monday) { _, _ ->
                assertTrue(sync.state.value.canStart(CampusData.Classrooms))
                assertFalse(sync.state.value.canClear(CampusData.Calendars))
            }
        } finally {
            release.countDown()
        }
        worker.join()
        assertEquals(1, logins)
        assertEquals(listOf(ScheduleKind.Course, ScheduleKind.Exam), queries)
        assertEquals(listOf(course, exam.copy(term = spring.id)), store.load("student").events)
        assertFalse(sync.state.value.syncing)
    }

    @Test fun cancellingAnImportCannotDropItsReplacementOrPublicWork() = runBlocking {
        val sync = ScheduleSync()
        val started = CompletableDeferred<Unit>()
        val old = launch {
            sync.submit(ScheduleKind.Exam, monday) { _, _ ->
                started.complete(Unit)
                awaitCancellation()
            }
        }
        started.await()
        sync.submit(ScheduleKind.Course, monday) { _, _ -> error("Unexpected worker") }
        sync.submit(CampusData.Classrooms, monday) { _, _ ->
            sync.cancelImport()
            assertFalse(sync.state.value.importing)
            assertFalse(sync.state.value.canClear(CampusData.Classrooms))
            sync.submit(ScheduleKind.Course, monday) { _, _ ->
                old.join()
                assertEquals(setOf(CampusData.Classrooms, ScheduleKind.Course), sync.state.value.active.keys)
            }
        }
        assertTrue(old.isCancelled)
        assertFalse(sync.state.value.syncing)
    }

    @Test fun fullSyncReservesEverySourceUntilItFinishes() = runBlocking {
        val sync = ScheduleSync()
        sync.submit(SyncAction.All, monday) { _, _ ->
            for (action in CampusData.entries + ScheduleKind.entries + SyncAction.All) {
                assertFalse(sync.state.value.canStart(action))
            }
        }
        assertTrue(sync.state.value.canStart(SyncAction.All))
    }

    @Test fun failedSignInIsNotRetriedByTheNextKind() = runBlocking {
        var attempts = 0
        val importer = ScheduleImport("student", PersonalScheduleStore(files.root)) { _, _ ->
            attempts++
            throw CampusSignInException("Rejected")
        }
        for (kind in ScheduleKind.entries) {
            val result = runCatching { importer.update(Proxy.NO_PROXY, calendarTerm, listOf(kind)) }
            assertTrue(result.exceptionOrNull() is CampusSignInException)
        }
        assertEquals(1, attempts)
    }

    @Test fun aQueryFailureDoesNotPoisonTheSessionButChangingRoutesStartsAnother() = runBlocking {
        val routes = mutableListOf<Proxy>()
        val importer = ScheduleImport("student", PersonalScheduleStore(files.root)) { proxy, _ ->
            routes += proxy
            val query: ScheduleQuery = { _, kind ->
                if (kind == ScheduleKind.Course) throw EamsServerException(500)
                listOf(exam)
            }
            query
        }
        val direct = Proxy.NO_PROXY
        val campus = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", 1080))
        val errors = importer.update(direct, calendarTerm, listOf(ScheduleKind.Course))
        assertTrue(errors[ScheduleKind.Course] is EamsServerException)
        assertTrue(importer.update(direct, calendarTerm, listOf(ScheduleKind.Exam)).isEmpty())
        assertTrue(importer.update(campus, calendarTerm, listOf(ScheduleKind.Exam)).isEmpty())
        assertEquals(listOf(direct, campus), routes)
    }

    @Test fun vpnTransitionStopsSyncBeforeOrAfterLoadingTheCalendar() = runBlocking {
        var proxy: Proxy? = null
        val before = resolveSyncTarget({ proxy }) { error("Unexpected calendar lookup") }
        assertSame(SyncTarget.VpnChanging, before)
        proxy = Proxy.NO_PROXY
        val after = resolveSyncTarget({ proxy }) {
            proxy = null
            calendarTerm
        }
        assertSame(SyncTarget.VpnChanging, after)
    }

    @Test fun syncUsesTheCurrentRouteAfterLoadingTheCalendar() = runBlocking {
        var proxy = Proxy.NO_PROXY
        val target = resolveSyncTarget({ proxy }) {
            proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", 1080))
            calendarTerm
        }
        assertEquals(SyncTarget.Ready(calendarTerm, proxy), target)
    }

    @Test fun missingTermAndCalendarFailureAreDistinct() = runBlocking {
        val direct = { Proxy.NO_PROXY }
        assertSame(SyncTarget.NoTerm, resolveSyncTarget(direct) { null })
        assertSame(SyncTarget.CalendarUnavailable, resolveSyncTarget(direct) { throw IOException("Offline") })
    }

    @Test fun onlyTheRequestedKindIsFetchedAndAnEmptyResponseCanClearOnlyThatKind() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        val requests = mutableListOf<ScheduleKind>()
        for (selected in ScheduleKind.entries) {
            store.replace("student", term, ScheduleKind.Course, listOf(course))
            store.replace("student", term, ScheduleKind.Exam, listOf(exam))
            store.updateSchedule("student", term, selected) { kind ->
                requests += kind
                emptyList()
            }
            assertEquals(listOf(course, exam).filter { it.kind != selected }, store.load("student").events)
        }
        assertEquals(ScheduleKind.entries, requests)
    }

    @Test fun aFullImportKeepsOnlyTheFailedPartOfTheOldSchedule() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        val failure = EamsServerException(500)
        for (failed in ScheduleKind.entries) {
            store.replace("student", term, ScheduleKind.Course, listOf(course))
            store.replace("student", term, ScheduleKind.Exam, listOf(exam))
            val queries = mutableListOf<ScheduleKind>()
            val errors = store.updateSchedules("student", term, ScheduleKind.entries) { kind ->
                queries += kind
                if (kind == failed) throw failure
                emptyList()
            }
            assertEquals(ScheduleKind.entries, queries)
            assertEquals(mapOf(failed to failure), errors)
            assertEquals(failed, store.load("student").events.single().kind)
        }
    }

    @Test fun cancellingDuringCoursesPreventsAnExamRequest() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        val sync = launch {
            store.updateSchedules("student", term, ScheduleKind.entries) { kind ->
                assertEquals(ScheduleKind.Course, kind)
                cancel()
                throw IOException("Interrupted")
            }
        }
        sync.join()
        assertTrue(sync.isCancelled)
        assertTrue(store.savedTerms("student").isEmpty())
    }

    @Test fun queryFailuresKeepThePreviousSnapshotAndOriginalError() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        store.replace("student", term, ScheduleKind.Course, listOf(course))
        for (error in listOf(CampusSignInException("Session expired"), EamsServerException(502))) {
            val result = runCatching { store.updateSchedule("student", term, ScheduleKind.Course) { throw error } }
            assertSame(error, result.exceptionOrNull())
            assertEquals(listOf(course), store.load("student").events)
        }
    }

    @Test fun cancelledQueryCannotCommitItsResult() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        store.replace("first", term, ScheduleKind.Course, listOf(course))
        val sync = launch {
            store.updateSchedule("first", term, ScheduleKind.Course) {
                cancel()
                emptyList()
            }
        }
        sync.join()
        assertTrue(sync.isCancelled)
        assertEquals(listOf(course), store.load("first").events)
    }

    @Test fun rejectedReplacementDoesNotAffectEitherSnapshot() = runBlocking {
        val store = PersonalScheduleStore(files.root)
        store.replace("student", term, ScheduleKind.Course, listOf(course))
        val result = runCatching { store.updateSchedule("student", term, ScheduleKind.Course) { listOf(exam) } }
        assertTrue(result.exceptionOrNull() is ScheduleSaveException)
        assertEquals(listOf(course), store.load("student").events)
    }
}
