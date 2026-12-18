package io.github.yan233th.shiepknot.campus

import android.webkit.CookieManager
import java.net.Proxy
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Continue the current WebView profile's IDS transaction. Call on an IO dispatcher. */
internal suspend fun signInCampusWeb(
    page: URI, site: CampusWebSite, username: String, cookies: CookieManager, proxy: Proxy,
    readPassword: () -> String,
): URI? {
    val context = currentCoroutineContext()
    return signInWithIds(page, username, readPassword, site) { url, fields ->
        context.ensureActive()
        val connection = url.toURL().openConnection(proxy) as HttpsURLConnection
        try {
            connection.connectTimeout = 8000
            connection.readTimeout = 12000
            cookies.getCookie(url.toString())?.let { connection.setRequestProperty("Cookie", it) }
            val reply = connection.campusRequest(fields, maxBytes = 512 * 1024)
            context.ensureActive()
            for ((name, values) in connection.headerFields) {
                if (name.equals("Set-Cookie", true)) values.forEach { cookies.setCookie(url.toString(), it) }
            }
            reply
        } finally { connection.disconnect() }
    }
}
