package io.github.yan233th.shiepknot.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CampusShortcutsTest {
    @Test
    fun catalogMatchesProductChoices() {
        val items = CampusShortcuts.all
        assertEquals(4, items.size)

        val app = items.first { it.target == ShortcutTarget.APP }
        assertEquals(CampusShortcuts.E_SHIEP_PACKAGE, app.packageName)

        val urls = items.filter { it.target == ShortcutTarget.URL }.map { it.url }
        assertTrue(urls.contains(CampusShortcuts.EHALL_URL))
        assertTrue(urls.contains(CampusShortcuts.JW_URL))
        assertTrue(urls.contains(CampusShortcuts.CAMPUS_HOST_URL))
        assertTrue(CampusShortcuts.EHALL_URL.startsWith("https://ehall."))
        assertEquals("https://jw.shiep.edu.cn/eams/index.action", CampusShortcuts.JW_URL)
        assertTrue(CampusShortcuts.CAMPUS_HOST_URL.startsWith("http://10.50.2.206"))
    }
}
