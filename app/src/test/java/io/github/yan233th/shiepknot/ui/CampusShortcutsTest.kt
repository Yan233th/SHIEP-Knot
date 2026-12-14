package io.github.yan233th.shiepknot.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CampusShortcutsTest {
    @Test
    fun onlyEmbeddedSitesNeedACampusRoute() {
        val embedded = CampusShortcuts.all.filter { it.site != null }
        assertEquals(
            setOf("https://jw.shiep.edu.cn/eams/login.action", CampusShortcuts.CAMPUS_HOST_URL),
            embedded.map { it.url }.toSet(),
        )
    }

    @Test
    fun catalogMatchesProductChoices() {
        val items = CampusShortcuts.all
        assertEquals(4, items.size)

        val app = items.first { it.target == ShortcutTarget.APP }
        assertEquals(CampusShortcuts.E_SHIEP_PACKAGE, app.packageName)

        val urls = items.filter { it.target == ShortcutTarget.URL }.map { it.url }
        assertTrue(urls.contains(CampusShortcuts.EHALL_URL))
        assertTrue(urls.contains(CampusShortcuts.CAMPUS_HOST_URL))
        assertTrue(CampusShortcuts.EHALL_URL.startsWith("https://ehall."))
        assertTrue(urls.contains("https://jw.shiep.edu.cn/eams/login.action"))
        assertTrue(CampusShortcuts.CAMPUS_HOST_URL.startsWith("http://10.50.2.206"))
    }
}
