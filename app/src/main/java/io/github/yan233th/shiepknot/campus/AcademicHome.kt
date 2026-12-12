package io.github.yan233th.shiepknot.campus

import android.webkit.CookieManager
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.Proxy
import javax.net.ssl.HttpsURLConnection

// EAMS treats WebView's X-Requested-With as an AJAX request and omits the document head.
internal fun academicHomeDocument(
    cookies: CookieManager, proxy: Proxy, userAgent: String?,
): WebResourceResponse? {
    val url = academicHome.toString()
    val connection = academicHome.toURL().openConnection(proxy) as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.connectTimeout = 8000
        connection.readTimeout = 12000
        userAgent?.let { connection.setRequestProperty("User-Agent", it) }
        cookies.getCookie(url)?.let { connection.setRequestProperty("Cookie", it) }
        if (connection.responseCode != 200 ||
            !connection.contentType?.substringBefore(';').equals("text/html", ignoreCase = true)) return null

        val data = connection.inputStream.use { it.readNBytes(MAX_DOCUMENT_BYTES + 1) }
        if (data.size > MAX_DOCUMENT_BYTES) return null
        val headers = mutableMapOf("Cache-Control" to "no-store")
        for ((name, values) in connection.headerFields) {
            when (name?.lowercase()) {
                "set-cookie" -> values.forEach { cookies.setCookie(url, it) }
                "content-security-policy", "referrer-policy", "permissions-policy",
                "x-frame-options", "x-content-type-options", "cross-origin-opener-policy",
                "cross-origin-embedder-policy" -> headers[name] = values.joinToString(", ")
            }
        }
        return WebResourceResponse("text/html", "UTF-8", 200, "OK", headers, ByteArrayInputStream(data))
    } catch (_: IOException) {
        return null
    } finally {
        connection.disconnect()
    }
}

private const val MAX_DOCUMENT_BYTES = 512 * 1024
