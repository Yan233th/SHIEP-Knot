package io.github.yan233th.shiepknot.ui

import io.github.yan233th.shiepknot.campus.CampusWebSite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CampusShortcutsTest {
    @Test
    fun paymentOpensTheOfficialPageOutsideTheShortcutGrid() {
        val payment = CampusShortcuts.paymentCode
        assertEquals(ShortcutTarget.URL, payment.target)
        assertEquals(CampusWebSite.EPAY, payment.site)
        assertTrue(CampusShortcuts.grid.none { it.site == payment.site })
    }

    @Test
    fun onlyAcademicAndElectricityUseTheEmbeddedBrowserInTheGrid() {
        val links = CampusShortcuts.grid.filter { it.target == ShortcutTarget.URL }
        assertNull(links.single { it.url == CampusShortcuts.EHALL_URL }.site)
        assertEquals(CampusWebSite.ACADEMIC, links.single { it.url == CampusWebSite.ACADEMIC.entry }.site)
        assertEquals(CampusWebSite.ENERGY, links.single { it.url == CampusShortcuts.CAMPUS_HOST_URL }.site)
    }

    @Test
    fun catalogMatchesProductChoices() {
        val items = CampusShortcuts.grid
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
