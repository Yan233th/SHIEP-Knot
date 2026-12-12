package io.github.yan233th.shiepknot.schedule

import java.io.IOException
import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EamsSessionTest {
    private val ids = URI("https://ids.shiep.edu.cn/authserver/login")
    private val callback = "http://jw.shiep.edu.cn/eams/login.action"

    @Test fun callbackPreservesOpaqueQueryWhileUpgradingTransport() {
        assertEquals(URI("https://jw.shiep.edu.cn/eams/login.action?ticket=a%2Bb"),
            checkedEamsRedirect(ids, "$callback?ticket=a%2Bb"))
        for (redirect in listOf("https://outside.example/eams", "http://ids.shiep.edu.cn/authserver", "$callback#x",
            "https://user@jw.shiep.edu.cn/eams", "https://jw.shiep.edu.cn:8443/eams")) {
            assertThrows(IOException::class.java) { checkedEamsRedirect(ids, redirect) }
        }
    }
}
