package io.github.yan233th.shiepknot.schedule

import java.io.IOException
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EamsCoursesTest {
    private val monday = LocalDate.of(2030, 3, 4)
    private val term = TeachingTerm(TermId("2029-2030", 2), monday, monday, monday.plusWeeks(8))

    private fun page(activity: String = "", from: Int = 2) = """
        <table id="manualArrangeCourseTable"></table>
        <script>
        var table0 = new CourseTable(100,91); var unitCount = 13;
        $activity
        table0.marshalTable($from,1,9);
        </script>
    """.trimIndent()

    @Test fun matchesSchoolYearAndTermInsteadOfUsingDefaultOrNewest() {
        val catalog = """{semesters:{y0:[{id:7,schoolYear:"2029-2030",name:"1"},{id:9,schoolYear:"2029-2030",name:"2"}]}}"""
        assertEquals("9", findEamsSemester(catalog, term.id))
        assertThrows(IOException::class.java) { findEamsSemester(catalog, TermId("2030-2031", 2)) }
    }

    @Test fun preservesWeekdayAndNoncontiguousSlotsAndHonorsTheRendererOffset() {
        val mask = "001010".padEnd(53, '0')
        val html = page("""
            activity = new TaskActivity("42,73"," 王老师,李老师 ","123","A, \"B\"","19","R1","$mask");
            index =2*unitCount+1; table0.activities[index][table0.activities[index].length]=activity;
            index =2*unitCount+2; table0.activities[index][table0.activities[index].length]=activity;
            index =2*unitCount+5; table0.activities[index][table0.activities[index].length]=activity;
        """, from = 3)
        val result = parseEamsCourses(html, term)
        assertEquals(listOf(monday.plusDays(2), monday.plusDays(16)), result.map { it.date }.distinct())
        assertEquals(listOf(2..3, 6..6, 2..3, 6..6), result.map { it.periods })
        assertEquals(listOf("A, \"B\""), result.map { it.title }.distinct())
        assertEquals(listOf("R1"), result.map { it.location }.distinct())
        assertEquals(listOf("王老师,李老师"), result.map { it.instructor }.distinct())
    }

    @Test fun acceptsTheSchoolEmptyGridAndRejectsMissingOrChangedResults() {
        assertEquals(emptyList<ScheduleEvent>(), parseEamsCourses(page(), term))
        assertThrows(IOException::class.java) { parseEamsCourses("<form>Sign in</form>", term) }
        assertThrows(IOException::class.java) { parseEamsCourses(page().replace("marshalTable", "unknown"), term) }
        assertThrows(IOException::class.java) { parseEamsCourses(page("activity=new TaskActivity();"), term) }
    }
}
