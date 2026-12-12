package io.github.yan233th.shiepknot.campus

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CampusWebSignInTest {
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

    @Test fun preservesTheOpaqueTicketOnEachServiceCallback() {
        val query = "?ticket=ST-example%2B%2F%3D"
        assertEquals(URI(ACADEMIC_SIGN_IN_URL + query), campusCallback(ACADEMIC_CAS_SERVICE + query, false))
        assertEquals(URI(ENERGY_URL + query), campusCallback(ENERGY_URL + query, true))
    }

    @Test fun rejectsMissingBlankDuplicateOrAdditionalCallbackParameters() {
        for ((service, energy) in listOf(ACADEMIC_CAS_SERVICE to false, ENERGY_URL to true)) {
            for (query in listOf("", "?", "?ticket=", "?ticket=%20", "?other=ST-example",
                "?ticket=x&ticket=y", "?extra=1&ticket=x", "?ticket=x&extra=1", "?ticket=x;extra=1", "?ticket=x&")) {
                assertNull(campusCallback(service + query, energy))
            }
        }
    }
}
