package io.github.yan233th.shiepknot.schedule

import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EamsExamsTest {
    private val term = TermId("2025-2026", 1)

    private fun row(vararg cells: String): String =
        cells.joinToString("", "<tr>", "</tr>") { "<td>$it</td>" }

    private fun result(vararg rows: String): String {
        val header = row("课程序号", "课程名称", "考试类型", "考试日期", "考试安排", "考试地点", "考试情况", "其它说明")
        return """<table width="100%" class="formTable">$header${rows.joinToString("")}</table>"""
    }

    @Test fun arrangedExamUsesItsCivilDateAndTimeWhileInstructorScheduledRowsRemainUndated() {
        val undated = """<tr><td>00000</td><td>Sample B</td><td>期末考试</td><td colspan="5">请咨询任课教师时间地点</td></tr>"""
        val arranged = row("00001", "Example A &amp; B", "期末考试", "<font>2026-03-09</font>",
            "08:30~10:30", "See instructor", "正常", "")
        val exam = parseEamsExams(term, result(undated, arranged)).single()
        assertEquals(ScheduleEvent(term, ScheduleKind.Exam, "Example A & B", LocalDate.of(2026, 3, 9),
            LocalTime.of(8, 30), LocalTime.of(10, 30), "See instructor"), exam)
    }

    @Test fun onlyTheRecognizedEmptyExamTableCanReplaceAnExistingTerm() {
        assertEquals(emptyList<ScheduleEvent>(), parseEamsExams(term, result()))
        assertThrows(IOException::class.java) { parseEamsExams(term, "<form>Login</form>") }
        assertThrows(IOException::class.java) {
            parseEamsExams(term, result(row("00000", "Example", "期末考试", "2026-03-10", "TBA", "A", "", "")))
        }
        assertThrows(IOException::class.java) {
            parseEamsExams(term, result("<tr><td>Unexpected partial row"))
        }
    }
}
