package io.github.yan233th.shiepknot.campus

import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import org.junit.Assert.assertEquals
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
            assertEquals("flow-test", idsFields(energyPage, energyForm, renew = true)["execution"])
            assertThrows(IOException::class.java) { idsFields(energyPage, energyForm) }

            val otherPortSpelling = if (service.contains(":80")) "http://10.50.2.206/" else "http://10.50.2.206:80/"
            val changedQueries = listOf(
                "?service=$encoded", "?renew=false&service=$encoded", "?renew=true&renew=true&service=$encoded",
                "?renew=true&service=$encoded&service=$encoded", "?renew=true&service=$otherPortSpelling",
                "?renew=true&service=$encoded&extra=1",
            )
            for (changed in changedQueries) {
                assertThrows(IOException::class.java) { idsFields(URI("$ids$changed"), energyForm, renew = true) }
                assertThrows(IOException::class.java) { idsFields(energyPage, form.replace(query, changed), renew = true) }
            }
            assertThrows(CampusSignInException::class.java) {
                idsFields(energyPage, energyForm.replace("</form>", "<input name='otp' type='text'></form>"), renew = true)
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
                idsFields(URI("$ids$targetQuery"), form.replace(query, targetQuery), renew)
            }
        }
    }
}
