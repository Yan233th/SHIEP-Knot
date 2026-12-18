package io.github.yan233th.shiepknot.ui

import io.github.yan233th.shiepknot.campus.CampusWebSite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CampusShortcutsTest {
    @Test
    fun inKnotContainsExactlyTheAccountScopedSites() {
        assertEquals(
            listOf(CampusWebSite.EPAY, CampusWebSite.ACADEMIC, CampusWebSite.ENERGY),
            CampusShortcut.inKnot.map { it.site },
        )
    }

    @Test
    fun inKnotShortcutsKeepTheirPortalDestinations() {
        assertEquals("https://epay.shiep.edu.cn/plat/", CampusShortcut.EPAY.site?.home)
        assertEquals("https://jw.shiep.edu.cn/eams/login.action", CampusShortcut.ACADEMIC.site?.entry)
        assertEquals("http://10.50.2.206/", CampusShortcut.ENERGY.site?.entry)
    }

    @Test
    fun onlyAcademicAndEnergyRequireTheCampusNetwork() {
        assertEquals(
            listOf(CampusShortcut.ACADEMIC, CampusShortcut.ENERGY),
            CampusShortcut.entries.filter { it.requiresCampusNetwork },
        )
    }

    @Test
    fun externalContainsOnlyTheCampusAppAndEhall() {
        assertEquals(listOf(CampusShortcut.E_SHIEP, CampusShortcut.EHALL), CampusShortcut.external)
        CampusShortcut.external.forEach { assertNull(it.site) }
        assertEquals("cn.edu.shiep.iportal", CampusShortcut.E_SHIEP_PACKAGE)
        assertEquals("https://ehall.shiep.edu.cn/", CampusShortcut.EHALL_URL)
    }
}
