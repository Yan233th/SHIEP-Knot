package io.github.yan233th.shiepknot.campus

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CampusWebSignInTest {
    private val logout = URI("https://jw.shiep.edu.cn/eams/logout.action")
    private val idsLogout = URI("https://ids.shiep.edu.cn/authserver/logout")
    private val landing = URI("http://ids.shiep.edu.cn/authserver/login")

    @Test fun signOutClosesOnlyAfterBothLogoutRequests() {
        val first = AcademicSignOut.IDLE.next(logout, "GET", redirect = false, gesture = true)
        assertEquals(AcademicSignOut.EAMS, first)
        val second = first.next(idsLogout, "GET", redirect = true, gesture = false)
        assertEquals(AcademicSignOut.IDS, second)
        assertEquals(AcademicSignOut.COMPLETE, second.next(landing, "GET", redirect = true, gesture = false))
        assertFalse(CampusWebSite.ACADEMIC.allows(landing))
    }

    @Test fun expiryAndInterruptedSignOutLeaveTheBrowserOpen() {
        val idle = AcademicSignOut.IDLE
        assertEquals(idle, idle.next(logout, "GET", redirect = false, gesture = false))
        assertEquals(idle, idle.next(logout, "GET", redirect = true, gesture = true))
        assertEquals(idle, idle.next(idsLogout, "GET", redirect = true, gesture = false))
        assertEquals(idle, idle.next(landing, "GET", redirect = true, gesture = false))
        assertEquals(idle, AcademicSignOut.EAMS.next(landing, "GET", redirect = true, gesture = false))
        val last = AcademicSignOut.IDS
        assertEquals(idle, last.next(landing, "GET", redirect = false, gesture = true))
        assertEquals(idle, last.next(landing, "POST", redirect = true, gesture = false))
        for (other in listOf(academicHome, null, URI("$landing#part"), URI("https://outside.example/authserver/login"),
            URI("https://ids.shiep.edu.cn/authserver/login?service=$ACADEMIC_CAS_SERVICE"))) {
            assertEquals(idle, last.next(other, "GET", redirect = true, gesture = false))
        }
    }

    @Test fun onlyTheAcademicHomeNavigationNeedsAFullDocument() {
        val site = CampusWebSite.ACADEMIC
        val home = URI("https://jw.shiep.edu.cn/eams/home.action")
        assertTrue(site.needsFullDocument(home, true, "GET"))
        assertFalse(site.needsFullDocument(home, false, "GET"))
        assertFalse(site.needsFullDocument(home, true, "POST"))
        assertFalse(CampusWebSite.ENERGY.needsFullDocument(home, true, "GET"))
        for (other in listOf(
            "$home?partial=1", "$home#anchor", "http://jw.shiep.edu.cn/eams/home.action",
            "https://jw.shiep.edu.cn:8443/eams/home.action", "https://example.org/eams/home.action",
            "https://jw.shiep.edu.cn/eams/home!welcome.action", ACADEMIC_SIGN_IN_URL, ENERGY_URL,
        )) assertFalse(site.needsFullDocument(URI(other), true, "GET"))
    }

    @Test fun ehallUpgradesOnlySameHostHttpRedirects() {
        val site = CampusWebSite.EHALL
        val redirect = URI("http://ehall.shiep.edu.cn:80/portal/page?lang=zh%2BCN#home")
        assertEquals("https://ehall.shiep.edu.cn/portal/page?lang=zh%2BCN#home",
            site.upgradeNavigation(redirect, redirect = true))
        assertNull(site.upgradeNavigation(redirect, redirect = false))
        assertNull(site.upgradeNavigation(URI("http://ehall.shiep.edu.cn:8080/"), redirect = true))
        assertNull(site.upgradeNavigation(URI("http://outside.example/"), redirect = true))
        assertNull(site.upgradeNavigation(URI(EHALL_URL), redirect = true))
        assertFalse(site.allows(redirect))
    }

    @Test fun ehallResourcesDoNotExpandSignInOrTopLevelNavigation() {
        for (host in listOf("ucp.shiep.edu.cn", "work.shiep.edu.cn", "light.shiep.edu.cn")) {
            val resource = URI("https://$host/widget")
            assertTrue(CampusWebSite.EHALL.allows(resource, mainFrame = false))
            assertFalse(CampusWebSite.EHALL.allows(resource))
            assertFalse(CampusWebSite.EHALL.isCallback(resource))
            assertFalse(CampusWebSite.EHALL.allows(URI("http://$host/widget"), mainFrame = false))
            assertFalse(CampusWebSite.ACADEMIC.allows(resource, mainFrame = false))
        }
    }

    @Test fun onlyTheSelectedServicesOfficialLoginPageStartsSignIn() {
        val login = "https://ids.shiep.edu.cn/authserver/login"
        val academic = URI("$login?service=$ACADEMIC_CAS_SERVICE")
        val energy = URI("$login?renew=true&service=http%3A%2F%2F10.50.2.206%3A80%2F")
        val ehall = URI("$login?service=https%3A%2F%2Fehall.shiep.edu.cn%2F")
        for (site in CampusWebSite.entries) {
            assertEquals(site == CampusWebSite.ACADEMIC, site.isIdsLogin(academic))
            assertEquals(site == CampusWebSite.ENERGY, site.isIdsLogin(energy))
            assertEquals(site == CampusWebSite.EHALL, site.isIdsLogin(ehall))
        }
        assertFalse(CampusWebSite.EHALL.isIdsLogin(URI("$ehall&renew=true")))
        assertTrue(CampusWebSite.EHALL.allows(URI(EHALL_URL)))
        assertFalse(CampusWebSite.EHALL.allows(academicHome))
        assertFalse(CampusWebSite.ENERGY.isIdsLogin(URI("$login?service=$ENERGY_URL")))
    }
}
