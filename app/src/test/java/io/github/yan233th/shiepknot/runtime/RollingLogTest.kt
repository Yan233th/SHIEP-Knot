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
        assertEquals("one\ntwo", log.text())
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
}
