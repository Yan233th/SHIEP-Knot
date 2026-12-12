package io.github.yan233th.shiepknot.schedule

import io.github.yan233th.shiepknot.campus.ACADEMIC_SIGN_IN_URL
import io.github.yan233th.shiepknot.campus.CampusSignInException
import io.github.yan233th.shiepknot.campus.EAMS_HOST
import io.github.yan233th.shiepknot.campus.IDS_HOST
import io.github.yan233th.shiepknot.campus.idsFields
import java.io.IOException
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.net.URLEncoder

/** A single, in-memory IDS/EAMS sign-in. Call from a worker thread. */
internal class EamsSession(private val proxy: Proxy = Proxy.NO_PROXY) {
    private val cookies = listOf(IDS_HOST, EAMS_HOST).associateWith {
        CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER)
    }

    fun login(username: String, password: String) {
        cookies.values.forEach { it.cookieStore.removeAll() }
        val entry = request(URI(ACADEMIC_SIGN_IN_URL))
        if (entry.isHome()) return
        val form = idsFields(entry.uri, entry.body)

        val challenge = request(entry.uri.resolve("needCaptcha.html?username=" + encode(username)))
        if (challenge.uri.host != IDS_HOST || challenge.body.trim() != "false") {
            throw CampusSignInException("The school requires additional verification")
        }
        val result = request(entry.uri, form + mapOf("username" to username, "password" to password))
        if (!result.isHome()) throw CampusSignInException("Academic sign-in did not complete")
    }

    fun get(path: String): String = academicPage(request(eams(path)))

    fun post(path: String, fields: Map<String, String>): String = academicPage(request(eams(path), fields))

    private fun academicPage(page: Page): String {
        if (page.uri.host != EAMS_HOST || page.uri.path == "/eams/login.action") {
            throw CampusSignInException("Academic session expired")
        }
        return page.body
    }

    private data class Page(val uri: URI, val body: String) {
        fun isHome() = uri.host == EAMS_HOST && uri.path == "/eams/home.action" &&
            ("退出" in body || "logout.action" in body)
    }

    private fun request(initial: URI, fields: Map<String, String>? = null): Page {
        var uri = initial
        var body = fields?.entries?.joinToString("&") { encode(it.key) + "=" + encode(it.value) }
            ?.toByteArray(Charsets.UTF_8)
        repeat(10) {
            val connection = uri.toURL().openConnection(proxy) as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10000
                connection.readTimeout = 15000
                connection.useCaches = false
                connection.setRequestProperty("User-Agent", "SHIEP-Knot")
                val cookieJar = cookies.getValue(uri.host)
                for ((key, values) in cookieJar.get(uri, emptyMap())) {
                    connection.setRequestProperty(key, values.joinToString("; "))
                }
                body?.let {
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                    connection.setFixedLengthStreamingMode(it.size)
                    connection.outputStream.use { stream -> stream.write(it) }
                }
                val status = connection.responseCode
                cookieJar.put(uri, connection.headerFields.filterKeys { it != null })
                when (status) {
                    301, 302, 303, 307, 308 -> {
                        val location = connection.getHeaderField("Location") ?: throw IOException()
                        if (body != null && status in 307..308) throw IOException()
                        uri = checkedEamsRedirect(uri, location)
                        body = null
                    }
                    200 -> {
                        val bytes = connection.inputStream.use { it.readNBytes(MAX_PAGE_SIZE + 1) }
                        if (bytes.size > MAX_PAGE_SIZE) throw IOException()
                        return Page(uri, bytes.toString(Charsets.UTF_8))
                    }
                    in 500..599 -> throw EamsServerException(status)
                    else -> throw IOException()
                }
            } catch (e: EamsServerException) {
                throw e
            } catch (e: IOException) {
                // Network exceptions may include a service ticket or student ID in their URL.
                throw IOException("Academic request to ${uri.host} failed (${e.javaClass.simpleName})")
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many academic sign-in redirects")
    }
}

internal class EamsServerException(val status: Int) : IOException("Academic service returned HTTP $status")

private const val MAX_PAGE_SIZE = 4 * 1024 * 1024
private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")

private fun eams(path: String): URI {
    require(path.startsWith("/eams/"))
    return URI("https://$EAMS_HOST$path")
}

internal fun checkedEamsRedirect(base: URI, location: String): URI {
    val next = try { base.resolve(location) } catch (_: IllegalArgumentException) { throw IOException("Invalid school redirect") }
    if (next.userInfo == null && next.fragment == null) {
        if (next.scheme == "https" && next.port in setOf(-1, 443) && next.host in setOf(IDS_HOST, EAMS_HOST)) return next
        if (next.scheme == "http" && next.port in setOf(-1, 80) && next.host == EAMS_HOST && next.path.startsWith("/eams/")) {
            // EAMS registers an HTTP CAS service URL. Send its ticket over TLS to the same service.
            return URI("https://$EAMS_HOST" + next.rawPath + (next.rawQuery?.let { "?$it" } ?: ""))
        }
    }
    throw IOException("Unexpected academic sign-in destination")
}
