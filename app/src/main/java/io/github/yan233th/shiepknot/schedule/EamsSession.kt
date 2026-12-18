package io.github.yan233th.shiepknot.schedule

import io.github.yan233th.shiepknot.campus.ACADEMIC_SIGN_IN_URL
import io.github.yan233th.shiepknot.campus.CampusReply
import io.github.yan233th.shiepknot.campus.CampusSignInException
import io.github.yan233th.shiepknot.campus.CampusWebSite
import io.github.yan233th.shiepknot.campus.EAMS_HOST
import io.github.yan233th.shiepknot.campus.IDS_HOST
import io.github.yan233th.shiepknot.campus.campusRequest
import io.github.yan233th.shiepknot.campus.signInWithIds
import java.io.IOException
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.Proxy
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.ensureActive

/** A single, in-memory IDS/EAMS sign-in. Call from a worker thread. */
internal class EamsSession(private val proxy: Proxy, private val context: CoroutineContext) {
    private val cookies = listOf(IDS_HOST, EAMS_HOST).associateWith {
        CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER)
    }

    fun login(username: String, readPassword: () -> String) {
        cookies.values.forEach { it.cookieStore.removeAll() }
        val result = requestEams(URI(ACADEMIC_SIGN_IN_URL), ::exchange) { page ->
            signInWithIds(page, username, readPassword, CampusWebSite.ACADEMIC, ::exchange)
                ?: throw CampusSignInException("Academic sign-in did not complete")
        }
        if (!result.isHome()) throw CampusSignInException("Academic sign-in did not complete")
    }

    fun get(path: String): String = academicPage(requestEams(eams(path), ::exchange))

    fun post(path: String, fields: Map<String, String>): String =
        academicPage(requestEams(eams(path), ::exchange, fields))

    private fun academicPage(page: EamsPage): String {
        if (page.uri.path == "/eams/login.action") throw CampusSignInException("Academic session expired")
        return page.body
    }

    private fun exchange(uri: URI, fields: Map<String, String>?): CampusReply {
        context.ensureActive()
        val connection = uri.toURL().openConnection(proxy) as HttpsURLConnection
        try {
            connection.connectTimeout = 10000
            connection.readTimeout = 15000
            val cookieJar = cookies.getValue(uri.host)
            for ((key, values) in cookieJar.get(uri, emptyMap())) {
                connection.setRequestProperty(key, values.joinToString("; "))
            }
            val reply = connection.campusRequest(fields, MAX_PAGE_SIZE)
            cookieJar.put(uri, connection.headerFields.filterKeys { it != null })
            if (reply.status in 500..599) throw EamsServerException(reply.status)
            return reply
        } catch (e: EamsServerException) {
            throw e
        } catch (e: IOException) {
            // Network exceptions may include a service ticket or student ID in their URL.
            throw IOException("Academic request to ${uri.host} failed (${e.javaClass.simpleName})")
        } finally {
            connection.disconnect()
        }
    }
}

internal class EamsPage(val uri: URI, val body: String) {
    fun isHome() = uri.host == EAMS_HOST && uri.path == "/eams/home.action" &&
        ("退出" in body || "logout.action" in body)
}

internal fun requestEams(
    initial: URI,
    exchange: (URI, Map<String, String>?) -> CampusReply,
    fields: Map<String, String>? = null,
    onSignIn: ((URI) -> URI)? = null,
): EamsPage {
    var uri = initial
    var signIn = onSignIn
    repeat(10) { hop ->
        val post = if (hop == 0) fields else null
        val reply = exchange(uri, post)
        when (reply.status) {
            200 -> return EamsPage(uri, reply.body)
            301, 302, 303 -> Unit
            307, 308 -> if (post != null) throw IOException("Unexpected academic POST redirect")
            else -> throw IOException("Academic request failed")
        }
        uri = checkedEamsRedirect(uri, reply.location ?: throw IOException("Missing academic redirect"))
        if (uri.host == IDS_HOST) {
            uri = signIn?.invoke(uri) ?: throw CampusSignInException("Academic session expired")
            signIn = null
        }
    }
    throw IOException("Too many academic sign-in redirects")
}

internal class EamsServerException(val status: Int) : IOException("Academic service returned HTTP $status")

private const val MAX_PAGE_SIZE = 4 * 1024 * 1024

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
