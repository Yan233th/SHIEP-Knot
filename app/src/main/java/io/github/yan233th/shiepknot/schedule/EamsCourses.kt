package io.github.yan233th.shiepknot.schedule

import java.io.IOException
import java.time.LocalTime

private const val dataQuery = "/eams/dataQuery.action"
private const val courseTable = "/eams/courseTableForStd!courseTable.action"
private fun changed(): Nothing = throw IOException("Academic timetable format changed")

private val semesterTag = Regex("""\bid\s*=\s*["'](semesterBar\w*Semester)["']""")
private val defaultSemester = Regex("""\.semesterCalendar\(\s*\{[^}]*?\bvalue\s*:\s*["'](\d+)["']""")
private val semesterEntry = Regex(
    """\{\s*id\s*:\s*(\d+)\s*,\s*schoolYear\s*:\s*"([\d-]+)"\s*,\s*name\s*:\s*"(\d+)"\s*\}""",
)

internal fun EamsSession.semesterId(formHtml: String, term: TeachingTerm): String {
    val tag = semesterTag.find(formHtml)?.groupValues?.get(1) ?: changed()
    val selected = defaultSemester.find(formHtml)?.groupValues?.get(1) ?: changed()
    val calendar = post(dataQuery, mapOf("tagId" to tag, "dataType" to "semesterCalendar", "value" to selected, "empty" to "false"))
    return findEamsSemester(calendar, term.id)
}

internal fun findEamsSemester(calendar: String, term: TermId): String =
    semesterEntry.findAll(calendar).singleOrNull { entry ->
        entry.groupValues[2] == term.year && entry.groupValues[3] == term.number.toString()
    }?.groupValues?.get(1) ?: throw IOException("Academic term unavailable")

private val studentView = Regex(
    """if\s*\(\s*jQuery\(["']#courseTableType["']\)\.val\(\)\s*==\s*["']std["']\s*\)\s*\{\s*bg\.form\.addInput\(\s*form\s*,\s*["']ids["']\s*,\s*["'](\d+)["']""",
)
private val inputs = Regex("""<input\b[^>]*>""", RegexOption.IGNORE_CASE)
private val inputAttribute = Regex("""\b([\w.-]+)\s*=\s*["']([^"']*)["']""")

internal fun EamsSession.courses(term: TeachingTerm, semesterId: (String) -> String): List<ScheduleEvent> {
    val form = get("/eams/courseTableForStd.action")
    if ("courseTableForm" !in form || "courseTableForStd!courseTable.action" !in form) changed()
    val student = studentView.find(form)?.groupValues?.get(1) ?: changed()
    val ignoreHead = inputs.findAll(form).map { tag ->
        inputAttribute.findAll(tag.value).associate { it.groupValues[1] to it.groupValues[2] }
    }.singleOrNull { it["name"] == "ignoreHead" }?.get("value") ?: changed()
    val project = post(dataQuery, mapOf("dataType" to "projectId")).trim()
    if (!project.matches(Regex("""\d+"""))) changed()
    return parseEamsCourses(post(courseTable, mapOf(
        "setting.kind" to "std", "ids" to student, "ignoreHead" to ignoreHead, "startWeek" to "1",
        "semester.id" to semesterId(form), "project.id" to project,
    )), term)
}

private val courseGrid = Regex("""<table\b[^>]*\bid\s*=\s*["']manualArrangeCourseTable["']""", RegexOption.IGNORE_CASE)
private val tableScript = Regex("""<script\b[^>]*>(.*?)</script\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val activityStart = Regex("""\bactivity\s*=\s*new\s+TaskActivity\s*\(""")
private val slot = Regex("""\bindex\s*=\s*(\d+)\s*\*\s*unitCount\s*\+\s*(\d+)\s*;""")
private val renderer = Regex("""\btable0\.marshalTable\(\s*(\d+)\s*,\s*1\s*,\s*(\d+)\s*\)""")
private val jsString = Regex("""\s*(?:"((?:\\.|[^"\\])*)"|'((?:\\.|[^'\\])*)')\s*""")
private val escaped = Regex("""\\(u[0-9a-fA-F]{4}|x[0-9a-fA-F]{2}|[\s\S])""")

private fun decodeJsString(text: String) = escaped.replace(text) { match ->
    val escape = match.groupValues[1]
    when (escape.first()) {
        'u', 'x' -> escape.substring(1).toInt(16).toChar().toString()
        'n' -> "\n"
        'r' -> "\r"
        't' -> "\t"
        '\\', '"', '\'', '/' -> escape
        else -> changed()
    }
}

internal fun parseEamsCourses(html: String, term: TeachingTerm): List<ScheduleEvent> {
    if (!courseGrid.containsMatchIn(html)) changed()
    val script = tableScript.findAll(html).map { it.groupValues[1] }
        .singleOrNull { Regex("""\btable0\s*=\s*new\s+CourseTable\s*\(""").containsMatchIn(it) } ?: changed()
    val units = Regex("""\bunitCount\s*=\s*(\d+)\s*;""").find(script)?.groupValues?.get(1)?.toIntOrNull()
    if (units != bellSchedule.size) changed()
    val range = renderer.find(script) ?: changed()
    val from = range.groupValues[1].toIntOrNull()?.takeIf { it in 1..54 } ?: changed()
    val lastWeek = range.groupValues[2].toIntOrNull()?.takeIf { it in 1..53 } ?: changed()
    val starts = activityStart.findAll(script).toList()
    if (starts.size != Regex("""\bnew\s+TaskActivity\b""").findAll(script).count()) changed()
    val events = mutableSetOf<ScheduleEvent>()
    for ((index, marker) in starts.withIndex()) {
        val body = script.substring(marker.range.last + 1, starts.getOrNull(index + 1)?.range?.first ?: script.length)
        var position = 0
        val fields = List(7) { field ->
            val literal = jsString.matchAt(body, position) ?: changed()
            position = literal.range.last + 1
            if (field < 6 && body.getOrNull(position++) != ',') changed()
            decodeJsString((literal.groups[1] ?: literal.groups[2])!!.value)
        }
        if (!body.startsWith(")", position)) changed()
        val instructor = fields[1].trim()
        val title = fields[3].trim()
        val location = fields[5].trim()
        val weeks = fields[6]
        if (title.isEmpty() || weeks.length != 53 || weeks.any { it != '0' && it != '1' }) changed()
        val periods = slot.findAll(body.substring(position)).map { m ->
            val day = m.groupValues[1].toIntOrNull() ?: changed()
            val period = m.groupValues[2].toIntOrNull() ?: changed()
            if (day !in 0..6 || period !in bellSchedule.indices) changed()
            day to period
        }.toList()
        if (periods.isEmpty()) changed()
        for ((day, slots) in periods.groupBy({ it.first }, { it.second })) {
            val sorted = slots.distinct().sorted()
            var offset = 0
            while (offset < sorted.size) {
                val first = sorted[offset++]
                var last = first
                while (offset < sorted.size && sorted[offset] == last + 1) last = sorted[offset++]
                for (bit in weeks.indices) {
                    // Same origin as the school's TaskActivity_New.js week formatter.
                    val week = bit - from + 2
                    if (weeks[bit] != '1' || week !in 1..lastWeek) continue
                    val date = term.monday.plusWeeks((week - 1).toLong()).plusDays(day.toLong())
                    if (date < term.start || date > term.end) continue
                    events += ScheduleEvent(term.id, ScheduleKind.Course, title, date,
                        LocalTime.parse(bellSchedule[first].start), LocalTime.parse(bellSchedule[last].end),
                        location, instructor)
                }
            }
        }
    }
    return events.sortedWith(compareBy({ it.date }, { it.start }, { it.title }))
}
