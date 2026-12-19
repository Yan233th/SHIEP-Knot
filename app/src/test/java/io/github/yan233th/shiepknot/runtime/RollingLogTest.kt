package io.github.yan233th.shiepknot.runtime

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RollingLogTest {
    @Test
    fun readersGetTheCurrentTailAndCatchUpWithoutLosingChunks() = runBlocking {
        val log = RollingLog(maxChars = 12)
        log.appendLine("before")
        val reader = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(2000) { log.snapshots.take(2).toList() }
        }
        log.appendRaw("one")
        log.appendRaw("two")
        assertEquals(listOf("before\n", "onetwo"), reader.await())
        log.appendLine("three")
        assertEquals("onetwothree\n", log.snapshots.first())
        log.clear()
        assertEquals("", log.snapshots.first())
    }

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
    fun keepsAllCompleteLinesThatFitExactly() {
        val log = RollingLog(maxChars = 8)
        log.appendLine("aaa")
        log.appendLine("bbb")
        log.appendLine("ccc")
        assertEquals("bbb\nccc\n", log.text())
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

