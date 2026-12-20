package io.github.yan233th.shiepknot.schedule

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.Base64

internal data class SavedSchedule(val events: List<ScheduleEvent>, val incomplete: Boolean)

// Missing key: never saved. Null count: the file exists but could not be read.
internal data class SavedTerm(val id: TermId, val counts: Map<ScheduleKind, Int?>)
internal data class SavedPart(val count: Int?, val updatedAt: Instant)

/** Each atomic file holds one account's courses or exams for one term. Call on an IO thread. */
internal class PersonalScheduleStore(filesDir: File) {
    private val root = filesDir.toPath().resolve("personal-schedule-v1")

    private fun snapshots(account: String): List<Snapshot> {
        if (account.isBlank()) return emptyList()
        val directory = directory(account)
        if (Files.notExists(directory)) return emptyList()
        return Files.newDirectoryStream(directory, "*.events").use { paths ->
            buildList {
                for (path in paths) {
                    // Both on-disk formats already identify the source term in the file name.
                    val match = snapshotName.matchEntire(path.fileName.toString()) ?: continue
                    val (year, number, kind) = match.destructured
                    if (!validYear(year)) continue
                    add(Snapshot(path, TermId(year, number.toInt()), ScheduleKind.valueOf(kind)))
                }
            }
        }
    }

    private data class Snapshot(val path: Path, val term: TermId, val kind: ScheduleKind)

    fun load(account: String): SavedSchedule {
        val events = mutableListOf<ScheduleEvent>()
        var incomplete = false
        for (file in snapshots(account)) {
            val part = file.read()
            if (part == null) incomplete = true else events.addAll(part)
        }
        events.sortWith(compareBy({ it.date }, { it.start }, { it.end }, { it.kind }, { it.title }, { it.location }))
        return SavedSchedule(events, incomplete)
    }

    // Repeated meetings count as one course. Deferred exams belong to their source file.
    private fun Snapshot.count(): Int? = read()?.let { events ->
        if (kind == ScheduleKind.Course) events.distinctBy { it.title }.size else events.size
    }

    @Synchronized
    fun savedParts(account: String, term: TermId): Map<ScheduleKind, SavedPart> =
        snapshots(account).filter { it.term == term }.associate { file ->
            file.kind to SavedPart(file.count(), Files.getLastModifiedTime(file.path).toInstant())
        }

    // Keep even empty or unreadable snapshots removable.
    fun savedTerms(account: String): List<SavedTerm> = snapshots(account).groupBy { it.term }
        .map { (term, files) ->
            val counts = files.sortedBy { it.kind }.associate { it.kind to it.count() }
            SavedTerm(term, counts)
        }.sortedWith(compareByDescending<SavedTerm> { it.id.year }.thenByDescending { it.id.number })

    @Synchronized
    fun removeTerm(account: String, term: TermId) {
        snapshots(account).filter { it.term == term }.forEach { Files.deleteIfExists(it.path) }
    }

    @Synchronized
    fun removeAccount(account: String) {
        require(account.isNotBlank())
        directory(account).deleteDataDirectory()
    }

    private fun otherAccounts(account: String): List<Path> {
        if (Files.notExists(root)) return emptyList()
        val current = directory(account)
        return Files.newDirectoryStream(root).use { dirs ->
            dirs.filter { it != current && accountName.matches(it.fileName.toString()) && Files.isDirectory(it, NOFOLLOW_LINKS) }
        }
    }

    fun hasOtherSchedules(account: String): Boolean = otherAccounts(account).any { dir ->
        Files.newDirectoryStream(dir).use { it.iterator().hasNext() }
    }

    @Synchronized
    fun removeOtherSchedules(account: String) {
        otherAccounts(account).forEach { it.deleteDataDirectory() }
    }

    fun replace(account: String, term: TermId, kind: ScheduleKind, events: List<ScheduleEvent>) {
        require(account.isNotBlank())
        require(validYear(term.year))
        require(term.number in 1..2 && events.size <= maxEvents)
        val directory = Files.createDirectories(directory(account))
        val destination = directory.resolve("${term.year}_${term.number}_${kind.name}.events")
        val temp = Files.createTempFile(directory, ".import-", ".tmp")
        try {
            DataOutputStream(Files.newOutputStream(temp).buffered()).use { output ->
                output.writeInt(version2)
                output.writeInt(events.size)
                for (event in events) {
                    require(event.term == term && event.kind == kind && event.title.length <= maxText &&
                        event.location.length <= maxText && event.instructor.length <= maxText)
                    output.writeLong(event.date.toEpochDay())
                    output.writeLong(event.start.toNanoOfDay())
                    output.writeLong(event.end.toNanoOfDay())
                    output.writeUTF(event.title)
                    output.writeUTF(event.location)
                    output.writeUTF(event.instructor)
                }
            }
            Files.move(temp, destination, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    private fun directory(account: String): Path {
        val digest = MessageDigest.getInstance("SHA-256").digest(account.toByteArray(Charsets.UTF_8))
        return root.resolve(Base64.getUrlEncoder().withoutPadding().encodeToString(digest))
    }

    private fun Snapshot.read(): List<ScheduleEvent>? = try {
        DataInputStream(Files.newInputStream(path).buffered()).use { input ->
            val header = input.readInt()
            val count = if (header == version2) input.readInt() else header
            require(count in 0..maxEvents)
            List(count) {
                val date = LocalDate.ofEpochDay(input.readLong())
                val start = LocalTime.ofNanoOfDay(input.readLong())
                val end = LocalTime.ofNanoOfDay(input.readLong())
                val title = input.readUTF()
                val location = input.readUTF()
                val instructor = if (header == version2) input.readUTF() else ""
                require(title.length <= maxText && location.length <= maxText && instructor.length <= maxText)
                ScheduleEvent(term, kind, title, date, start, end, location, instructor)
            }.also { require(input.read() == -1) }
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: DateTimeException) {
        null
    }

    private companion object {
        // The original format starts with a nonnegative event count.
        const val version2 = -2
        val accountName = Regex("[A-Za-z0-9_-]{43}")
        val academicYear = Regex("""\d{4}-\d{4}""")
        val snapshotName = Regex("""($academicYear)_([12])_(Course|Exam)\.events""")
        fun validYear(year: String) = academicYear.matches(year) && year.takeLast(4).toInt() == year.take(4).toInt() + 1
        const val maxEvents = 4096
        const val maxText = 512
    }
}
