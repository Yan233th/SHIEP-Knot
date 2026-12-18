package io.github.yan233th.shiepknot.schedule

import io.github.yan233th.shiepknot.campus.ACADEMIC_SIGN_IN_URL
import io.github.yan233th.shiepknot.campus.CampusReply
import io.github.yan233th.shiepknot.campus.CampusSignInException
import io.github.yan233th.shiepknot.campus.CampusWebSite
import io.github.yan233th.shiepknot.campus.signInWithIds
import java.io.IOException
import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EamsSessionTest {
    private val ids = URI("https://ids.shiep.edu.cn/authserver/login")
    private val callback = "http://jw.shiep.edu.cn/eams/login.action"
    private val entry = URI(ACADEMIC_SIGN_IN_URL)
    private val login = "$ids?service=$callback"

    @Test fun onlyIdsRequestsTheLoginPageAndOnlyEamsFollowsTheCallback() {
        val ticket = "?ticket=ST-test%2B"
        val home = entry.resolve("home.action")
        val requests = mutableListOf<URI>()
        fun exchange(uri: URI, fields: Map<String, String>?): CampusReply {
            requests += uri
            assertNull(fields)
            return when (uri) {
                entry -> CampusReply(302, location = login)
                URI(login) -> CampusReply(302, location = callback + ticket)
                URI("$entry$ticket") -> CampusReply(302, location = "home.action")
                home -> CampusReply(200, "logout.action")
                else -> error("Unexpected request")
            }
        }
        val result = requestEams(entry, ::exchange) { page ->
            checkNotNull(signInWithIds(page, "test", { "test" }, CampusWebSite.ACADEMIC, ::exchange))
        }
        assertTrue(result.isHome())
        assertEquals(listOf(entry, URI(login), URI("$entry$ticket"), home), requests)
    }

    @Test fun repeatedSignInAndExpiredSessionsDoNotRestartAuthentication() {
        val redirect = CampusReply(302, location = login)
        var attempts = 0
        assertThrows(CampusSignInException::class.java) {
            requestEams(entry, { _, _ -> redirect }) {
                attempts++
                URI("$entry?ticket=ST-test")
            }
        }
        assertEquals(1, attempts)
        assertThrows(CampusSignInException::class.java) {
            requestEams(entry.resolve("courseTableForStd.action"), { _, _ -> redirect })
        }
    }

    @Test fun neverReplaysAnAcademicPostOnRedirect() {
        for (status in listOf(307, 308)) {
            var requests = 0
            assertThrows(IOException::class.java) {
                requestEams(entry, { _, _ ->
                    requests++
                    CampusReply(status, location = "home.action")
                }, fields = mapOf("field" to "value"))
            }
            assertEquals(1, requests)
        }
    }

    @Test fun callbackPreservesOpaqueQueryWhileUpgradingTransport() {
        assertEquals(URI("https://jw.shiep.edu.cn/eams/login.action?ticket=a%2Bb"),
            checkedEamsRedirect(ids, "$callback?ticket=a%2Bb"))
        for (redirect in listOf("https://outside.example/eams", "http://ids.shiep.edu.cn/authserver", "$callback#x",
            "https://user@jw.shiep.edu.cn/eams", "https://jw.shiep.edu.cn:8443/eams")) {
            assertThrows(IOException::class.java) { checkedEamsRedirect(ids, redirect) }
        }
    }
}
