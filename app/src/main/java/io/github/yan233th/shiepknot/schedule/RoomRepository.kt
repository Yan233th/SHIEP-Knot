package io.github.yan233th.shiepknot.schedule

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val origin = "https://yan233th.github.io/SHIEP-Knot/data/"
private const val maxBytes = 4 * 1024 * 1024

internal class RoomRepository(filesDir: File, private val fetch: (String) -> ByteArray = ::download) {
    private val directory = File(filesDir, "room-data-v1")
    private val lock = Mutex()
    private val checkedFiles = mutableSetOf<File>()
    private var last: TermRooms? = null
    private val calendarChanges = MutableStateFlow(0)
    val calendarRevision = calendarChanges.asStateFlow()

    suspend fun usage(): List<CampusUsage> = withContext(Dispatchers.IO) {
        lock.withLock {
            CampusData.entries.mapNotNull { directory.toPath().resolve(it.folder).usage(it) }
        }
    }

    suspend fun clear(data: CampusData) = withContext(Dispatchers.IO) {
        lock.withLock {
            val folder = directory.toPath().resolve(data.folder)
            try {
                folder.deleteDataDirectory()
            } finally {
                // A cached room day also embeds the calendar used to resolve its week.
                last = null
                checkedFiles.removeAll { it.toPath().startsWith(folder) }
                if (data == CampusData.Calendars) calendarChanges.value++
            }
        }
    }

    // Display never needs the remote index, even when the local calendar is missing.
    suspend fun cachedWeek(date: LocalDate): CampusWeek = withContext(Dispatchers.IO) {
        candidateYears(date).asSequence().mapNotNull { year ->
            cached(File(directory, "calendar/$year.json")) { doc ->
                AcademicCalendar(parseCalendar(doc, year), parseBreaks(doc))
            }
        }.weekAt(date)
    }

    suspend fun ensureTerm(monday: LocalDate): TeachingTerm? = withContext(Dispatchers.IO) {
        lock.withLock {
            checkedFiles.remove(File(directory, "calendar/index.json"))
            val read = Documents(directory, checkedFiles, fetch)
            val term = read.calendarFor(monday).find { it.weekInView(monday) != null }
            currentCoroutineContext().ensureActive()
            save(read)
            term
        }
    }

    suspend fun refreshCalendar(monday: LocalDate): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val read = Documents(directory, checkedFiles, fetch, CampusData.Calendars)
            val terms = read.calendarFor(monday)
            currentCoroutineContext().ensureActive()
            save(read)
            terms.isNotEmpty()
        }
    }

    suspend fun refreshClassrooms(term: TeachingTerm): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val read = Documents(directory, checkedFiles, fetch, CampusData.Classrooms)
            val data = read.roomTerm(term)
            currentCoroutineContext().ensureActive()
            save(read)
            last = data
            data != null
        }
    }

    fun classroomUpdatedAt(term: TermId): Instant? =
        File(directory, term.roomPath).lastModified().takeIf { it > 0 }?.let(Instant::ofEpochMilli)

    suspend fun load(date: LocalDate, refresh: Boolean = false): RoomDay = withContext(Dispatchers.IO) {
        lock.withLock {
            last?.takeIf { !refresh && it.term.week(date) != null }?.let { return@withLock it.day(date) }
            val read = Documents(directory, checkedFiles, fetch, if (refresh) CampusData.Classrooms else null)
            val terms = read.calendarFor(date)
            val term = terms.find { it.week(date) != null }
            val data = if (term != null && term.week(date) != 0) read.roomTerm(term) else null
            currentCoroutineContext().ensureActive()
            save(read)
            if (refresh || data != null) last = data
            when {
                data != null -> data.day(date)
                term != null -> RoomDay.Unpublished
                terms.any { it.end < date } && terms.any { it.start > date } -> RoomDay.OutsideTerm
                else -> RoomDay.Unpublished
            }
        }
    }

    private fun save(read: Documents) {
        if (read.save()) {
            last = null
            calendarChanges.value++
        }
    }
}

private fun candidateYears(date: LocalDate): List<String> {
    val years = listOf(date.year - 1, date.year).map { "$it-${it + 1}" }
    return if (date.monthValue >= 9) years.reversed() else years
}

private fun localCalendar(directory: File, date: LocalDate): List<TeachingTerm> {
    for (year in candidateYears(date)) {
        val terms = cached(File(directory, "calendar/$year.json")) { parseCalendar(it, year) } ?: continue
        if (date >= terms.first().start.weekStart() && date <= terms.last().end) return terms
    }
    return emptyList()
}

private val TermId.roomPath get() = "rooms/$year/$number.json"

private class Documents(
    private val directory: File,
    private val checkedFiles: MutableSet<File>,
    private val fetch: (String) -> ByteArray,
    private val refresh: CampusData? = null,
) {
    private val pending = mutableMapOf<File, ByteArray>()

    suspend fun calendarFor(date: LocalDate): List<TeachingTerm> {
        val local = localCalendar(directory, date)
        val candidates = if (refresh == CampusData.Calendars) {
            // Week zero can start in August even when the academic year begins in September.
            listOf(local.firstOrNull()?.id?.year ?: candidateYears(date.plusDays(6)).first())
        } else {
            if (local.isNotEmpty()) return local
            candidateYears(date)
        }
        val years = read("calendar/index.json", missing = { !it.containsAll(candidates) }) { obj ->
            obj.getJSONArray("academicYears").strings().onEach { validatedYear(it) }.toSet()
        }
        val terms = mutableListOf<TeachingTerm>()
        for (year in candidates) {
            if (year !in years) continue
            val pair = read("calendar/$year.json") { parseCalendar(it, year) }
            terms += pair
            if (date >= pair.first().start.weekStart() && date <= pair.last().end) break
        }
        return terms
    }

    suspend fun roomTerm(term: TeachingTerm): TermRooms? {
        val listed = read("rooms/index.json", missing = { term.id !in it }) { doc -> doc.objects("terms").map { it.termId() } }
        if (term.id !in listed) return null
        val inventory = read("rooms/inventory.json", missing = { it.isEmpty() }) { doc ->
            doc.objects("rooms").mapNotNull { room ->
                val id = room.roomId()
                id.takeIf { room.objects("terms").any { it.termId() == term.id } }
            }.toSet()
        }
        val schedule = read(term.id.roomPath) { doc ->
            require(doc.termId() == term.id)
            buildMap {
                for (room in doc.objects("rooms")) {
                    val meetings = room.objects("meetings").map { meeting ->
                        val day = meeting.intIn("weekday", 1..7)
                        val first = meeting.intIn("startPeriod", 1..bellSchedule.size)
                        val end = meeting.intIn("endPeriod", first..bellSchedule.size)
                        val weeks = meeting.getJSONArray("weeks")
                        val active = (0 until weeks.length()).map { (weeks.get(it) as? Int)?.takeIf { w -> w in 1..53 }
                            ?: throw IllegalArgumentException("Invalid teaching week") }.toSet()
                        require(active.isNotEmpty())
                        RoomMeeting(day, first..end, active)
                    }
                    require(meetings.isNotEmpty() && put(room.roomId(), meetings) == null)
                }
                require(isNotEmpty())
            }
        }
        return TermRooms(term, inventory, schedule)
    }

    private suspend fun <T : Any> read(
        path: String,
        missing: (T) -> Boolean = { false },
        parse: (JSONObject) -> T,
    ): T {
        val context = currentCoroutineContext()
        context.ensureActive()
        val file = File(directory, path)
        val cached = if (refresh != null && path.startsWith("${refresh.folder}/")) null else cached(file, parse)
        if (cached != null && (file in checkedFiles || !missing(cached))) return cached
        return try {
            val bytes = runInterruptible { fetch(path) }
            context.ensureActive()
            decode(bytes, parse).also { pending[file] = bytes }
        } catch (e: IOException) {
            // An interrupted connection may report an I/O failure instead of cancellation.
            context.ensureActive()
            cached ?: throw e
        }
    }

    // Stage the validated downloads until all files required by this query have been read.
    fun save(): Boolean {
        for ((file, bytes) in pending) {
            val parent = Files.createDirectories(file.toPath().parent)
            val temp = Files.createTempFile(parent, ".room-", ".tmp")
            try {
                Files.write(temp, bytes)
                Files.move(temp, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                checkedFiles.add(file)
            } finally {
                Files.deleteIfExists(temp)
            }
        }
        return pending.keys.any { it.parentFile?.name == "calendar" && it.name != "index.json" }
    }
}

private fun <T> cached(file: File, parse: (JSONObject) -> T): T? {
    if (!file.isFile || file.length() > maxBytes) return null
    return try { decode(file.readBytes(), parse) } catch (_: IOException) { null }
}

private fun <T> decode(bytes: ByteArray, parse: (JSONObject) -> T): T = try {
    val doc = JSONObject(String(bytes, Charsets.UTF_8))
    require(doc.get("schemaVersion") == 1)
    parse(doc)
} catch (e: JSONException) {
    throw IOException("Invalid campus data", e)
} catch (e: IllegalArgumentException) {
    throw IOException("Invalid campus data", e)
} catch (e: DateTimeException) {
    throw IOException("Invalid campus data", e)
}

private fun download(path: String): ByteArray {
    val connection = URL(origin + path).openConnection() as HttpURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.connectTimeout = 8000
        connection.readTimeout = 12000
        val status = connection.responseCode
        if (status != HttpURLConnection.HTTP_OK) throw IOException("$path returned HTTP $status")
        return connection.inputStream.use { stream ->
            val bytes = stream.readNBytes(maxBytes + 1)
            if (bytes.size > maxBytes) throw IOException("$path exceeds size limit")
            bytes
        }
    } finally {
        connection.disconnect()
    }
}

private fun JSONObject.objects(key: String): List<JSONObject> = getJSONArray(key).run {
    List(length()) { getJSONObject(it) }
}

private fun JSONArray.strings(): List<String> = List(length()) {
    get(it) as? String ?: throw IllegalArgumentException("Expected text")
}

private fun JSONObject.text(key: String) = (get(key) as? String)?.takeIf { it.isNotBlank() }
    ?: throw IllegalArgumentException("Invalid $key")

private fun JSONObject.intIn(key: String, range: IntRange) = (get(key) as? Int)?.takeIf { it in range }
    ?: throw IllegalArgumentException("Invalid $key")

private val yearPattern = Regex("""\d{4}-\d{4}""")

private fun validatedYear(value: String): String {
    require(value.matches(yearPattern) && value.takeLast(4).toInt() == value.take(4).toInt() + 1)
    return value
}

private fun JSONObject.termId() = TermId(validatedYear(text("academicYear")), intIn("termNumber", 1..2))
private fun JSONObject.roomId() = RoomId(text("campus"), text("name"))

private fun parseBreaks(doc: JSONObject): Map<SchoolBreak, ClosedRange<LocalDate>> = buildMap {
    val events = doc.optJSONArray("events") ?: return@buildMap
    for (i in 0 until events.length()) {
        val event = events.optJSONObject(i) ?: continue
        val kind = when (event.optString("title")) {
            "寒假" -> SchoolBreak.WINTER
            "暑假" -> SchoolBreak.SUMMER
            else -> continue
        }
        try {
            val start = LocalDate.parse(event.optString("startDate"))
            val end = LocalDate.parse(event.optString("endDate"))
            if (start <= end) put(kind, start..end)
        } catch (_: DateTimeException) {
            // An optional event must not invalidate the teaching calendar.
        }
    }
}

private fun parseCalendar(doc: JSONObject, year: String): List<TeachingTerm> {
    require(doc.text("academicYear") == year)
    val terms = doc.objects("terms").map { item ->
        val term = TeachingTerm(TermId(year, item.intIn("number", 1..2)),
            LocalDate.parse(item.text("week0StartDate")), LocalDate.parse(item.text("week1Monday")),
            LocalDate.parse(item.text("endDate")))
        require(term.monday.dayOfWeek == DayOfWeek.MONDAY && ChronoUnit.DAYS.between(term.start, term.monday) in 1L..7L)
        require(term.monday <= term.end && term.monday.year == year.take(4).toInt() + term.id.number - 1)
        term
    }
    require(terms.map { it.id.number } == listOf(1, 2) && terms[0].end < terms[1].start)
    return terms
}
