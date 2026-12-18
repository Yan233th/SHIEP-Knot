package io.github.yan233th.shiepknot.campus

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun homeOpensTheServiceWithoutRevisitingTheAcademicLoginPage() {
        assertEquals("https://jw.shiep.edu.cn/eams/home.action", CampusWebSite.ACADEMIC.home)
        assertEquals(ENERGY_URL, CampusWebSite.ENERGY.home)
        for (site in CampusWebSite.entries) {
            assertTrue(site.isServicePage(URI(site.home)))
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

    @Test fun onlyTheSelectedServicesOfficialLoginPageStartsSignIn() {
        val login = "https://ids.shiep.edu.cn/authserver/login"
        val academic = URI("$login?service=$ACADEMIC_CAS_SERVICE")
        val energy = URI("$login?renew=true&service=http%3A%2F%2F10.50.2.206%3A80%2F")
        assertTrue(CampusWebSite.ACADEMIC.isIdsLogin(academic))
        assertTrue(CampusWebSite.ENERGY.isIdsLogin(energy))
        assertFalse(CampusWebSite.ACADEMIC.isIdsLogin(energy))
        assertFalse(CampusWebSite.ENERGY.isIdsLogin(academic))
        assertFalse(CampusWebSite.ENERGY.isIdsLogin(URI("$login?service=$ENERGY_URL")))
    }

    @Test fun paymentUsesOnlyTheOfficialHttpsSiteAndIds() {
        val site = CampusWebSite.EPAY
        assertEquals("https://epay.shiep.edu.cn/plat/pay", site.entry)
        assertEquals(site.entry, site.home)
        assertTrue(site.allows(URI(site.entry)))
        assertTrue(site.allows(URI("https://epay.shiep.edu.cn/plat/loginTransit")))
        assertTrue(site.allows(URI("https://ids.shiep.edu.cn/authserver/login")))
        for (other in listOf(
            "http://epay.shiep.edu.cn/", "https://epay.shiep.edu.cn:8443/",
            "https://epay.shiep.edu.cn.example.org/", "https://user@epay.shiep.edu.cn/",
            ACADEMIC_SIGN_IN_URL, ENERGY_URL, "file:///index.html", "javascript:void(0)",
        )) assertFalse(site.allows(URI(other)))
        assertFalse(CampusWebSite.ACADEMIC.allows(URI(site.entry)))
        assertFalse(CampusWebSite.ENERGY.allows(URI(site.entry)))
    }

    @Test fun paymentSignInRemainsOpenThroughThePageShellAndLoginChoice() {
        val site = CampusWebSite.EPAY
        assertFalse(site.endsInitialSignIn(URI(site.entry)))
        assertFalse(site.endsInitialSignIn(epayLoginChoice))
        assertTrue(site.allows(URI(EPAY_CAS_LOGIN)))
        assertTrue(site.endsInitialSignIn(URI("https://epay.shiep.edu.cn/plat/?name=loginTransit")))
        assertTrue(site.endsInitialSignIn(URI("https://epay.shiep.edu.cn/plat/shouyeUser")))
        assertTrue(CampusWebSite.ACADEMIC.endsInitialSignIn(academicHome))
        assertTrue(CampusWebSite.ENERGY.endsInitialSignIn(URI(ENERGY_URL)))
    }
}
