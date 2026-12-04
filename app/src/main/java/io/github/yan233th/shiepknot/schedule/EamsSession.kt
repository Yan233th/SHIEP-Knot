package io.github.yan233th.shiepknot.schedule

import java.io.IOException
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/** A single, in-memory IDS/EAMS sign-in. Call from a worker thread. */
internal class EamsSession(private val proxy: Proxy = Proxy.NO_PROXY) {
    private val cookies = listOf(IDS_HOST, EAMS_HOST).associateWith {
        CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER)
    }

    fun login(username: String, password: String) {
        cookies.values.forEach { it.cookieStore.removeAll() }
        val entry = request(eams("/eams/login.action"))
        if (entry.isHome()) return
        if (!isIdsLogin(entry.uri)) throw IOException("Unexpected academic sign-in page")
        val form = idsFields(entry.body)

        val challenge = request(entry.uri.resolve("needCaptcha.html?username=" + encode(username)))
        if (challenge.uri.host != IDS_HOST || challenge.body.trim() != "false") {
            throw EamsSignInException("The school requires additional verification")
        }
        val result = request(entry.uri, form + mapOf("username" to username, "password" to password))
        if (!result.isHome()) throw EamsSignInException("Academic sign-in did not complete")
    }

    fun get(path: String): String = academicPage(request(eams(path)))

    fun post(path: String, fields: Map<String, String>): String = academicPage(request(eams(path), fields))

    private fun academicPage(page: Page): String {
        if (page.uri.host != EAMS_HOST || page.uri.path == "/eams/login.action") {
            throw EamsSignInException("Academic session expired")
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

internal class EamsSignInException(message: String) : IOException(message)
internal class EamsServerException(val status: Int) : IOException("Academic service returned HTTP $status")

private const val EAMS_HOST = "jw.shiep.edu.cn"
private const val IDS_HOST = "ids.shiep.edu.cn"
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

private fun isIdsLogin(uri: URI): Boolean = uri.host == IDS_HOST && uri.path == "/authserver/login" &&
    uri.rawQuery?.split('&')?.singleOrNull()?.let {
        URLDecoder.decode(it, "UTF-8") == "service=http://$EAMS_HOST/eams/login.action"
    } == true

private val forms = Regex("""<form\b([^>]*)>(.*?)</form\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val inputs = Regex("""<input\b([^>]*)>""", RegexOption.IGNORE_CASE)
private val attribute = Regex("""([\w:-]+)\s*=\s*(["'])(.*?)\2""", RegexOption.DOT_MATCHES_ALL)
private fun attributes(tag: String) = attribute.findAll(tag).associate { it.groupValues[1] to it.groupValues[3] }

internal fun idsFields(html: String): Map<String, String> {
    val form = forms.findAll(html).singleOrNull { attributes(it.groupValues[1])["id"] == "casLoginForm" }
        ?: throw IOException("Academic sign-in form changed")
    val attrs = attributes(form.groupValues[1])
    val action = attrs["action"]?.let { runCatching { URI("https://$IDS_HOST").resolve(it) }.getOrNull() }
    if (action == null || !isIdsLogin(action) || !attrs["method"].equals("post", true)) {
        throw IOException("Academic sign-in form changed")
    }
    val elements = inputs.findAll(form.groupValues[2]).map { attributes(it.groupValues[1]) }.toList()
    if (elements.none { it["name"] == "username" && it["type"] == "text" } ||
        elements.none { it["name"] == "password" && it["type"] == "password" } ||
        elements.any { it["name"] == "captchaResponse" }) throw EamsSignInException("The school requires additional verification")
    val hidden = elements.filter { it["type"] == "hidden" && it.containsKey("name") }
        .associate { it.getValue("name") to it["value"].orEmpty() }
    if (hidden.keys != setOf("lt", "dllt", "execution", "_eventId", "rmShown") ||
        hidden["lt"].isNullOrEmpty() || hidden["execution"].isNullOrEmpty()) throw IOException("Academic sign-in form changed")
    return hidden
}
