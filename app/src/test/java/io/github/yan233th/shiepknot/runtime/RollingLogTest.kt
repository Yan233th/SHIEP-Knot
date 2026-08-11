package io.github.yan233th.shiepknot.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RollingLogTest {
    @Test
    fun appendsLines() {
        val log = RollingLog(maxChars = 1024)
        log.appendLine("one")
        log.appendLine("two")
        assertEquals("one\ntwo\n", log.text())
    }

    @Test
    fun keepsPipelineChunkOnNewLineAfterAppLine() {
        val log = RollingLog(maxChars = 1024)
        log.appendLine("app line")
        log.appendRaw("2026 pipeline")
        assertEquals("app line\n2026 pipeline", log.text())
    }

    @Test
    fun concatenatesSplitPipelineChunks() {
        val log = RollingLog(maxChars = 1024)
        log.appendRaw("2026/")
        log.appendRaw("08/11")
        assertEquals("2026/08/11", log.text())
    }

    @Test
    fun dropsOldestWhenOverLimit() {
        val log = RollingLog(maxChars = 20)
        log.appendLine("aaaaaaaaaa")
        log.appendLine("bbbbbbbbbb")
        log.appendLine("cccccccccc")
        val text = log.text()
        assertTrue(text.length <= 20)
        assertFalse(text.contains("aaaaaaaaaa"))
        assertTrue(text.contains("cccccccccc"))
    }

    @Test
    fun keepsTailOfHugeRawChunk() {
        val log = RollingLog(maxChars = 10)
        log.appendRaw("abcdefghijklmnop")
        assertEquals("ghijklmnop", log.text())
    }

    @Test
    fun hardCutsWhenWindowHasNoNewline() {
        val log = RollingLog(maxChars = 8)
        log.appendRaw("abcdefghij")
        assertEquals(8, log.text().length)
        assertEquals("cdefghij", log.text())
    }
}

