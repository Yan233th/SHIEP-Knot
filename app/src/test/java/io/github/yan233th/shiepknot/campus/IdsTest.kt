package io.github.yan233th.shiepknot.campus

import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class IdsTest {
    private val ids = URI("https://ids.shiep.edu.cn/authserver/login")
    private val callback = "http://jw.shiep.edu.cn/eams/login.action"
    private val query = "?service=http%3A%2F%2Fjw.shiep.edu.cn%2Feams%2Flogin.action"
    private val page = URI("$ids$query")
    private val form = """
        <form id="casLoginForm" method="post" action="/authserver/login$query">
        <input name="username" type="text" /><input type="password" name="password" />
        <input type="hidden" name="lt" value="login-test" /><input type="hidden" name="execution" value="flow-test" />
        <input type="hidden" name="dllt" value="userNamePasswordLogin" />
        <input type="hidden" name="_eventId" value="submit" /><input type="hidden" name="rmShown" value="1" />
        </form>
        <input name="captchaResponse" type="text" />
    """.trimIndent()
    private val ticket = "?ticket=ST-test%2B%2F%3D"
    private val loginForm = CampusReply(200, form)
    private val noCaptcha = CampusReply(200, " false\n")

    private fun signIn(vararg replies: CampusReply, login: URI = page, site: CampusWebSite = CampusWebSite.ACADEMIC): URI? {
        val expected = listOf(
            login to null,
            ids.resolve("needCaptcha.html?username=test%2Buser") to null,
            login to mapOf(
                "username" to "test+user", "password" to "test password",
                "lt" to "login-test", "execution" to "flow-test", "dllt" to "userNamePasswordLogin",
                "_eventId" to "submit", "rmShown" to "1",
            ),
        )
        var count = 0
        val result = signInWithIds(login, "test+user", {
            assertEquals(2, count)
            "test password"
        }, site) { uri, fields ->
            assertEquals(expected[count], uri to fields)
            replies[count++]
        }
        assertEquals(replies.size, count)
        return result
    }

    @Test fun submitsTheCheckedFormAndLeavesTheCallbackToTheCaller() {
        val redirect = CampusReply(303, location = callback + ticket)
        assertEquals(URI(ACADEMIC_SIGN_IN_URL + ticket), signIn(loginForm, noCaptcha, redirect))
    }

    @Test fun anExistingSessionNeedsOnlyTheInitialRequest() {
        val result = signInWithIds(page, "test", { error("Unnecessary password read") }, CampusWebSite.ACADEMIC) { uri, fields ->
            assertEquals(page, uri)
            assertNull(fields)
            CampusReply(302, location = callback + ticket)
        }
        assertEquals(URI(ACADEMIC_SIGN_IN_URL + ticket), result)
    }

    @Test fun paymentUsesTheSharedIdsFlowAndPreservesTheTransitUrl() {
        val site = CampusWebSite.EPAY
        val service = "https://epay.shiep.edu.cn/berserker-auth/cas/callback/wisedu" +
            "?redirectUrl=https%3A%2F%2Fepay.shiep.edu.cn%2Fplat%2F%3Fname%3DloginTransit"
        val paymentQuery = "?service=" + URLEncoder.encode(service, "UTF-8")
        val login = URI("$ids$paymentQuery")
        val entry = CampusReply(200, form.replace(query, paymentQuery))
        val result = service + "&" + ticket.removePrefix("?")
        val redirect = CampusReply(302, location = result)
        assertEquals(URI(result), signIn(redirect, login = login, site = site))
        assertEquals(URI(result), signIn(entry, noCaptcha, redirect, login = login, site = site))
        assertThrows(IOException::class.java) { idsFields(login, form, site) }
        assertThrows(CampusSignInException::class.java) {
            signIn(entry, CampusReply(200, "true"), login = login, site = site)
        }
        assertNull(signIn(login = login, site = CampusWebSite.ACADEMIC))
        assertNull(signIn(login = login, site = CampusWebSite.ENERGY))
    }

    @Test fun paymentRejectsOtherCallbacksAndModifiedReturnDestinations() {
        val site = CampusWebSite.EPAY
        val registered = epayCasService.toString()
        for (service in listOf(
            site.entry, ACADEMIC_CAS_SERVICE, ENERGY_URL, registered.substringBefore('?'),
            registered.replaceFirst("https:", "http:"), registered.replace("/wisedu", "/other"),
            registered.replace("loginTransit", "other"), registered.replace("epay.shiep.edu.cn%2F", "example.org%2F"),
            "$registered&extra=1", "$registered&${epayCasService.rawQuery}",
        )) {
            val login = URI("$ids?service=" + URLEncoder.encode(service, "UTF-8"))
            assertNull(signIn(login = login, site = site))
            val separator = if ('?' in service) '&' else '?'
            assertNull(campusCallback("$service${separator}ticket=ST-test", site))
        }
    }

    @Test fun requiredOrUnknownCaptchaStopsBeforeSubmittingCredentials() {
        for (reply in listOf(CampusReply(200, "true"), CampusReply(200, "unknown"), CampusReply(503, "false"))) {
            assertThrows(CampusSignInException::class.java) { signIn(loginForm, reply) }
        }
    }

    @Test fun rejectsUnrelatedDestinationsAndRedirectsThatWouldReplayThePost() {
        assertNull(signIn(login = URI("https://outside.example/authserver/login$query")))
        for (redirect in listOf(
            CampusReply(302, location = ENERGY_URL + ticket),
            CampusReply(307, location = callback + ticket),
            CampusReply(308, location = callback + ticket),
        )) assertNull(signIn(loginForm, noCaptcha, redirect))
    }

    @Test fun energyRenewsTheSessionAndKeepsItsOwnCallback() {
        val renewal = "?renew=true&service=http%3A%2F%2F10.50.2.206%3A80%2F"
        val login = URI("$ids$renewal")
        val entry = CampusReply(200, form.replace(query, renewal.replace("&", "&amp;")))
        val redirect = CampusReply(302, location = ENERGY_URL + ticket)
        assertEquals(URI(ENERGY_URL + ticket), signIn(entry, noCaptcha, redirect, login = login, site = CampusWebSite.ENERGY))
        assertNull(signIn(CampusReply(302, location = callback + ticket), login = login, site = CampusWebSite.ENERGY))
    }

    @Test fun requiresTheAcademicPasswordFormAndItsCurrentHiddenFields() {
        assertEquals("flow-test", idsFields(page, form)["execution"])
        assertThrows(IOException::class.java) { idsFields(page, form.replace("name=\"lt\"", "name=\"other\"")) }
        assertThrows(IOException::class.java) { idsFields(page, form.replace("method=\"post\"", "method=\"get\"")) }
        assertThrows(CampusSignInException::class.java) {
            idsFields(page, form.replace("</form>", "<input name=\"captchaResponse\" type=\"text\" /></form>"))
        }
    }

    @Test fun resolvesTheActionAtTheVerifiedDocument() {
        val explicitPort = "https://ids.shiep.edu.cn:443/authserver/login$query"
        for (action in listOf("login$query", query, page.toString(), explicitPort)) {
            assertEquals("flow-test", idsFields(URI(explicitPort),
                form.replace("/authserver/login$query", action))["execution"])
        }
    }

    @Test fun requiresTheExactAcademicServiceAtBothThePageAndFormAction() {
        val url = page.toString()
        val unexpected = listOf(
            url.replace("https://", "http://"),
            url.replace("ids.shiep.edu.cn", "outside.example"),
            url.replace("ids.shiep.edu.cn", "ids.shiep.edu.cn:8443"),
            url.replace("ids.shiep.edu.cn", "name@ids.shiep.edu.cn"),
            url.replace("/authserver/login", "/authserver/%6Cogin"),
            url.replace("jw.shiep.edu.cn", "other.example"),
            url.replace("?service=", "?service%3D"),
            url.replace("%3A", "%253A"),
            "$url&service=$callback",
            "$url#fragment",
        )
        for (candidate in unexpected) {
            assertThrows(IOException::class.java) { idsFields(URI(candidate), form) }
            assertThrows(IOException::class.java) { idsFields(page, form.replace("/authserver/login$query", candidate)) }
        }
    }

    @Test fun energyRequiresTheSameServiceAndRenewalAtBothEndpoints() {
        for (service in listOf("http://10.50.2.206/", "http://10.50.2.206:80/")) {
            val encoded = URLEncoder.encode(service, "UTF-8")
            val energyPage = URI("$ids?service=$encoded&renew=true")
            val energyForm = form.replace(query, "?renew=true&amp;service=$encoded")
            assertEquals("flow-test", idsFields(energyPage, energyForm, CampusWebSite.ENERGY)["execution"])
            assertThrows(IOException::class.java) { idsFields(energyPage, energyForm) }

            val otherPortSpelling = if (service.contains(":80")) "http://10.50.2.206/" else "http://10.50.2.206:80/"
            val changedQueries = listOf(
                "?service=$encoded", "?renew=false&service=$encoded", "?renew=true&renew=true&service=$encoded",
                "?renew=true&service=$encoded&service=$encoded", "?renew=true&service=$otherPortSpelling",
                "?renew=true&service=$encoded&extra=1",
            )
            for (changed in changedQueries) {
                assertThrows(IOException::class.java) { idsFields(URI("$ids$changed"), energyForm, CampusWebSite.ENERGY) }
                assertThrows(IOException::class.java) { idsFields(energyPage, form.replace(query, changed), CampusWebSite.ENERGY) }
            }
            assertThrows(CampusSignInException::class.java) {
                idsFields(energyPage, energyForm.replace("</form>", "<input name='otp' type='text'></form>"), CampusWebSite.ENERGY)
            }
        }
    }

    @Test fun rejectsUnexpectedServiceOrRenewalPolicy() {
        for ((service, renew) in listOf(
            callback to true, "http://10.50.2.206/" to false, "http://10.50.2.206:81/" to true,
            "http://10.50.2.206/admin/" to true, "https://outside.example/" to true,
        )) {
            val targetQuery = "?service=" + URLEncoder.encode(service, "UTF-8") + if (renew) "&renew=true" else ""
            assertThrows(IOException::class.java) {
                val site = if (renew) CampusWebSite.ENERGY else CampusWebSite.ACADEMIC
                idsFields(URI("$ids$targetQuery"), form.replace(query, targetQuery), site)
            }
        }
    }

    @Test fun preservesTheOpaqueTicketOnEachServiceCallback() {
        val query = "?ticket=ST-example%2B%2F%3D"
        assertEquals(URI(ACADEMIC_SIGN_IN_URL + query), campusCallback(ACADEMIC_CAS_SERVICE + query, CampusWebSite.ACADEMIC))
        assertEquals(URI(ENERGY_URL + query), campusCallback(ENERGY_URL + query, CampusWebSite.ENERGY))
    }

    @Test fun rejectsMissingBlankDuplicateOrAdditionalCallbackParameters() {
        for (site in CampusWebSite.entries) {
            for (query in listOf("", "?", "?ticket=", "?ticket=%20", "?other=ST-example",
                "?ticket=x&ticket=y", "?extra=1&ticket=x", "?ticket=x&extra=1", "?ticket=x;extra=1", "?ticket=x&")) {
                val callback = if (site == CampusWebSite.EPAY) {
                    "$epayCasService&" + query.removePrefix("?")
                } else site.entry + query
                assertNull(campusCallback(callback, site))
            }
        }
    }
}
