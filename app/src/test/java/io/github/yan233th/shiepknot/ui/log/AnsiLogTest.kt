package io.github.yan233th.shiepknot.ui.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnsiLogTest {
    @Test
    fun stripsSgrSequences() {
        val raw = "\u001B[38;5;118m[LOGIN]\u001B[0m hello"
        assertEquals("[LOGIN] hello", AnsiLog.strip(raw))
    }

    @Test
    fun annotatedStringKeepsVisibleText() {
        val raw = "\u001B[1m\u001B[38;5;34m✓ auth\u001B[0m done"
        val annotated = AnsiLog.toAnnotatedString(raw)
        assertEquals("✓ auth done", annotated.text)
        assertTrue(annotated.spanStyles.isNotEmpty())
    }

    @Test
    fun plainTextUnchanged() {
        val raw = "no colors here"
        assertEquals(raw, AnsiLog.strip(raw))
        assertEquals(raw, AnsiLog.toAnnotatedString(raw).text)
        assertFalse(raw.contains('\u001B'))
    }

    @Test
    fun annotatedLinesSplitAndCarryColor() {
        val raw = "\u001B[32mone\u001B[0m\ntwo\n"
        val lines = AnsiLog.toAnnotatedLines(raw)
        assertEquals(listOf("one", "two"), lines.map { it.text })
        assertEquals("one\ntwo", AnsiLog.toAnnotatedString(raw).text)
    }
}
