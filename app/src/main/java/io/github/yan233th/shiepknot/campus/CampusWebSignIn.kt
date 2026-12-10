package io.github.yan233th.shiepknot.campus

import android.webkit.CookieManager
import io.github.yan233th.shiepknot.model.ConnectionConfig
import io.github.yan233th.shiepknot.schedule.campusIdsFields
import java.io.IOException
import java.net.Proxy
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Continue the current WebView profile's IDS transaction. Call on an IO dispatcher. */
internal suspend fun signInCampusWeb(
    page: URI, energy: Boolean, config: ConnectionConfig, cookies: CookieManager, proxy: Proxy,
): URI? {
    if (config.username.isBlank() || config.password.isBlank()) return null
    val service = campusIdsService(page, renew = energy) ?: return null

    fun request(url: URI, fields: Map<String, String>? = null): Reply {
        val connection = url.toURL().openConnection(proxy) as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 8000
            connection.readTimeout = 12000
            connection.setRequestProperty("User-Agent", "SHIEP-Knot")
            cookies.getCookie(url.toString())?.let { connection.setRequestProperty("Cookie", it) }
            if (fields != null) {
                val body = fields.entries.joinToString("&") { encode(it.key) + "=" + encode(it.value) }
                    .toByteArray(Charsets.UTF_8)
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                try { connection.outputStream.use { it.write(body) } } finally { body.fill(0) }
            }
            val status = connection.responseCode
            for ((name, values) in connection.headerFields) {
                if (name.equals("Set-Cookie", true)) values.forEach { cookies.setCookie(url.toString(), it) }
            }
            return when (status) {
                302, 303 -> Reply(redirect = connection.getHeaderField("Location"))
                200 -> {
                    val bytes = connection.inputStream.use { it.readNBytes(512 * 1024 + 1) }
                    if (bytes.size > 512 * 1024) throw IOException("IDS response too large")
                    Reply(body = bytes.toString(Charsets.UTF_8))
                }
                else -> Reply()
            }
        } finally { connection.disconnect() }
    }

    val entry = request(page)
    entry.redirect?.let { return campusCallback(it, energy) }
    val form = campusIdsFields(page, entry.body, service, energy)
    val challenge = request(page.resolve("needCaptcha.html?username=" + encode(config.username)))
    if (challenge.body.trim() != "false") return null
    currentCoroutineContext().ensureActive()
    val result = request(page, form + mapOf("username" to config.username, "password" to config.password))
    return result.redirect?.let { campusCallback(it, energy) }
}

private data class Reply(val body: String = "", val redirect: String? = null)
private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")

internal fun campusCallback(location: String, energy: Boolean): URI? {
    val uri = try { URI(location) } catch (_: java.net.URISyntaxException) { return null }
    if (uri.rawUserInfo != null || uri.rawFragment != null) return null
    val query = uri.rawQuery ?: return null
    if (!query.startsWith("ticket=") || '&' in query || ';' in query ||
        URLDecoder.decode(query.substringAfter('='), "UTF-8").isBlank()) return null
    if (energy) {
        return uri.takeIf { it.scheme == "http" && it.host == ENERGY_HOST &&
            it.port in setOf(-1, 80) && it.rawPath in setOf("", "/") }
    }
    if (uri.host != EAMS_HOST || uri.rawPath != "/eams/login.action") return null
    return when {
        uri.scheme == "https" && uri.port in setOf(-1, 443) -> uri
        uri.scheme == "http" && uri.port in setOf(-1, 80) -> URI(ACADEMIC_SIGN_IN_URL + "?" + uri.rawQuery)
        else -> null
    }
}
