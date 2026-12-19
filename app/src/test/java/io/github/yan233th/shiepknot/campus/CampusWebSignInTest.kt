package io.github.yan233th.shiepknot.campus

import android.webkit.WebResourceRequest
import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CampusWebSignInTest {
    @Test fun onlyMainFrameGetsReceiveSpecialHandling() {
        fun request(mainFrame: Boolean, method: String) = object : WebResourceRequest {
            override fun isForMainFrame() = mainFrame
            override fun getMethod() = method
            override fun isRedirect() = false
            override fun hasGesture() = false
            override fun getUrl() = error("Unexpected URL lookup")
            override fun getRequestHeaders() = emptyMap<String, String>()
        }
        assertTrue(request(true, "GET").isMainFrameGet)
        assertFalse(request(false, "GET").isMainFrameGet)
        assertFalse(request(true, "POST").isMainFrameGet)
    }

    @Test fun academicSignOutStaysInTheBrowserWithoutRestartingSignIn() {
        val site = CampusWebSite.ACADEMIC
        val landing = URI("https://ids.shiep.edu.cn/authserver/login")
        for (page in listOf(
            URI("https://jw.shiep.edu.cn/eams/logout.action"),
            URI("https://ids.shiep.edu.cn/authserver/logout"),
            landing,
        )) {
            assertTrue(site.allows(page))
            assertFalse(site.isIdsLogin(page))
            assertNull(site.upgradeNavigation(page, redirect = true))
        }
        for (host in listOf("ids.shiep.edu.cn", "ids.shiep.edu.cn:80")) {
            val plain = URI("http://$host/authserver/login")
            assertFalse(site.allows(plain))
            assertNull(site.upgradeCallback(plain))
            assertEquals(landing.toString(), site.upgradeNavigation(plain, redirect = true))
        }
    }

    @Test fun onlyTheBareIdsLandingRedirectIsUpgraded() {
        val site = CampusWebSite.ACADEMIC
        val page = URI("http://ids.shiep.edu.cn/authserver/login")
        assertNull(site.upgradeNavigation(page, redirect = false))
        for (other in listOf(
            "$page?service=$ACADEMIC_CAS_SERVICE", "$page#section", "$page/",
            "http://ids.shiep.edu.cn:8080/authserver/login", "http://user@ids.shiep.edu.cn/authserver/login",
            "http://outside.example/authserver/login",
        )) {
            assertNull(site.upgradeNavigation(URI(other), redirect = true))
        }
        for (other in listOf(CampusWebSite.ENERGY, CampusWebSite.EPAY)) {
            assertNull(other.upgradeNavigation(page, redirect = true))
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
        assertTrue(site.needsFullDocument(home))
        assertFalse(CampusWebSite.ENERGY.needsFullDocument(home))
        for (other in listOf(
            "$home?partial=1", "$home#anchor", "http://jw.shiep.edu.cn/eams/home.action",
            "https://jw.shiep.edu.cn:8443/eams/home.action", "https://example.org/eams/home.action",
            "https://jw.shiep.edu.cn/eams/home!welcome.action", ACADEMIC_SIGN_IN_URL, ENERGY_URL,
        )) assertFalse(site.needsFullDocument(URI(other)))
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

    @Test fun epayUsesOnlyTheOfficialHttpsSiteAndIds() {
        val site = CampusWebSite.EPAY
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

    @Test fun epayStartsAtSingleSignOnAndHomeReturnsToThePortal() {
        val site = CampusWebSite.EPAY
        assertEquals(
            "https://epay.shiep.edu.cn/berserker-auth/cas/login/wisedu" +
                "?targetUrl=https://epay.shiep.edu.cn/plat/?name=loginTransit",
            site.entry,
        )
        assertEquals("https://epay.shiep.edu.cn/plat/", site.home)
        assertFalse(site.isIdsLogin(URI(site.entry)))
        assertTrue(site.isServicePage(URI("https://epay.shiep.edu.cn/plat/pay")))
    }
}
