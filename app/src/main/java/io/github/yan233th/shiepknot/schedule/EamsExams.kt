package io.github.yan233th.shiepknot.schedule

import java.io.IOException
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime

private const val examResultPath = "/eams/stdExamTable!examTable.action"

internal fun EamsSession.exams(term: TermId, semesterId: (String) -> String): List<ScheduleEvent> {
    val form = get("/eams/stdExamTable.action")
    if ("semesterForm" !in form || "stdExamTable!examTable.action?semester.id=" !in form) examFormatChanged()
    val id = semesterId(form)
    return parseEamsExams(term, get("$examResultPath?semester.id=$id"))
}

private fun examFormatChanged(): Nothing = throw IOException("Academic exam table format changed")

private val table = Regex("""<table\b[^>]*\bclass\s*=\s*["']formTable["'][^>]*>(.*?)</table\s*>""", RegexOption.DOT_MATCHES_ALL)
private val row = Regex("""<tr\b[^>]*>(.*?)</tr\s*>""", RegexOption.DOT_MATCHES_ALL)
private val rowStart = Regex("""<tr\b""")
private val cell = Regex("""<td\b([^>]*)>(.*?)</td\s*>""", RegexOption.DOT_MATCHES_ALL)
private val tags = Regex("""<[^>]+>""")
private val entity = Regex("""&(#(?:[0-9]+|[xX][0-9a-fA-F]+)|amp|lt|gt|quot|apos|nbsp);""")
private val whitespace = Regex("""[\s\u00a0]+""")
private val unscheduledSpan = Regex("""\bcolspan\s*=\s*["']?5\b""", RegexOption.IGNORE_CASE)
private val timeRange = Regex("""(\d{2}:\d{2})\s*~\s*(\d{2}:\d{2})""")
private val headings = listOf("课程序号", "课程名称", "考试类型", "考试日期", "考试安排", "考试地点", "考试情况", "其它说明")

private fun cellText(html: String): String {
    val plain = entity.replace(tags.replace(html, "")) {
        val name = it.groupValues[1]
        when (name) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            "nbsp" -> " "
            else -> {
                val point = if (name.startsWith("#x", ignoreCase = true)) name.drop(2).toIntOrNull(16)
                    else name.drop(1).toIntOrNull()
                if (point == null || !Character.isValidCodePoint(point)) examFormatChanged()
                String(Character.toChars(point))
            }
        }
    }
    return whitespace.replace(plain, " ").trim()
}

internal fun parseEamsExams(term: TermId, html: String): List<ScheduleEvent> {
    val content = table.findAll(html).singleOrNull()?.groupValues?.get(1) ?: examFormatChanged()
    val rows = row.findAll(content).map { match -> cell.findAll(match.groupValues[1]).toList() }.toList()
    if (rows.size != rowStart.findAll(content).count() ||
        rows.firstOrNull()?.map { cellText(it.groupValues[2]) } != headings) examFormatChanged()

    return rows.drop(1).mapNotNull { fields ->
        val values = fields.map { cellText(it.groupValues[2]) }
        if (values.size == 4 && unscheduledSpan.containsMatchIn(fields[3].groupValues[1]) &&
            "任课教师" in values[3] && "时间地点" in values[3]) return@mapNotNull null
        if (values.size != headings.size || values[1].isBlank()) examFormatChanged()
        val times = timeRange.matchEntire(values[4]) ?: examFormatChanged()
        try {
            val date = LocalDate.parse(values[3])
            val start = LocalTime.parse(times.groupValues[1])
            val end = LocalTime.parse(times.groupValues[2])
            if (end <= start) examFormatChanged()
            ScheduleEvent(term, ScheduleKind.Exam, values[1], date, start, end, values[5].ifBlank { values[7] })
        } catch (_: DateTimeException) {
            examFormatChanged()
        }
    }
}
