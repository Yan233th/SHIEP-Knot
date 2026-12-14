package io.github.yan233th.shiepknot.ui

import io.github.yan233th.shiepknot.campus.CampusWebSite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CampusShortcutsTest {
    @Test
    fun webShortcutsUseTheirOwnCampusSite() {
        val sites = CampusShortcuts.all.filter { it.target == ShortcutTarget.URL }.map { it.site }
        assertEquals(CampusWebSite.entries.toSet(), sites.toSet())
    }

    @Test
    fun catalogMatchesProductChoices() {
        val items = CampusShortcuts.all
        assertEquals(4, items.size)

        val app = items.first { it.target == ShortcutTarget.APP }
        assertEquals(CampusShortcuts.E_SHIEP_PACKAGE, app.packageName)

        val urls = items.filter { it.target == ShortcutTarget.URL }.map { it.url }
        assertTrue(urls.contains("https://ehall.shiep.edu.cn/"))
        assertTrue(urls.contains(CampusShortcuts.CAMPUS_HOST_URL))
        assertTrue(urls.contains("https://jw.shiep.edu.cn/eams/login.action"))
        assertTrue(CampusShortcuts.CAMPUS_HOST_URL.startsWith("http://10.50.2.206"))
    }
}
