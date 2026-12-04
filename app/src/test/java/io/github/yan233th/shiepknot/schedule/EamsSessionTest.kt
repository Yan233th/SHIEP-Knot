package io.github.yan233th.shiepknot.schedule

import java.io.IOException
import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EamsSessionTest {
    private val ids = URI("https://ids.shiep.edu.cn/authserver/login")
    private val callback = "http://jw.shiep.edu.cn/eams/login.action"
    private val form = """
        <form id="casLoginForm" method="post" action="/authserver/login?service=http%3A%2F%2Fjw.shiep.edu.cn%2Feams%2Flogin.action">
        <input name="username" type="text" /><input type="password" name="password" />
        <input type="hidden" name="lt" value="login-test" /><input type="hidden" name="execution" value="flow-test" />
        <input type="hidden" name="dllt" value="userNamePasswordLogin" />
        <input type="hidden" name="_eventId" value="submit" /><input type="hidden" name="rmShown" value="1" />
        </form>
        <input name="captchaResponse" type="text" />
    """.trimIndent()

    @Test fun callbackPreservesOpaqueQueryWhileUpgradingTransport() {
        assertEquals(URI("https://jw.shiep.edu.cn/eams/login.action?ticket=a%2Bb"),
            checkedEamsRedirect(ids, "$callback?ticket=a%2Bb"))
        for (redirect in listOf("https://outside.example/eams", "http://ids.shiep.edu.cn/authserver", "$callback#x",
            "https://user@jw.shiep.edu.cn/eams", "https://jw.shiep.edu.cn:8443/eams")) {
            assertThrows(IOException::class.java) { checkedEamsRedirect(ids, redirect) }
        }
    }

    @Test fun requiresTheAcademicPasswordFormAndItsCurrentHiddenFields() {
        assertEquals("flow-test", idsFields(form)["execution"])
        assertThrows(IOException::class.java) { idsFields(form.replace("jw.shiep.edu.cn", "other.example")) }
        assertThrows(IOException::class.java) { idsFields(form.replace("name=\"lt\"", "name=\"other\"")) }
        assertThrows(EamsSignInException::class.java) {
            idsFields(form.replace("</form>", "<input name=\"captchaResponse\" type=\"text\" /></form>"))
        }
    }
}
