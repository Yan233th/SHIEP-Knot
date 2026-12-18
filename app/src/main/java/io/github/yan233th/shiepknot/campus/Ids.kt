package io.github.yan233th.shiepknot.campus

import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

internal class CampusSignInException(message: String) : IOException(message)

/** Authenticate once and leave the validated service callback to the caller. */
internal fun signInWithIds(
    page: URI, username: String, readPassword: () -> String, site: CampusWebSite,
    request: (URI, Map<String, String>?) -> CampusReply,
): URI? {
    if (username.isBlank() || !site.isIdsLogin(page)) return null

    fun callback(reply: CampusReply): URI? {
        if (reply.status != 302 && reply.status != 303) return null
        return reply.location?.let { campusCallback(it, site) }
    }

    val entry = request(page, null)
    if (entry.status != 200) return callback(entry)
    val form = idsFields(page, entry.body, site)
    val check = page.resolve("needCaptcha.html?username=" + URLEncoder.encode(username, "UTF-8"))
    val challenge = request(check, null)
    if (challenge.status != 200 || challenge.body.trim() != "false") {
        throw CampusSignInException("The school requires additional verification")
    }
    val password = readPassword().takeIf { it.isNotBlank() } ?: return null
    return callback(request(page, form + mapOf("username" to username, "password" to password)))
}

private val forms = Regex("""<form\b([^>]*)>(.*?)</form\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val inputs = Regex("""<input\b([^>]*)>""", RegexOption.IGNORE_CASE)
private val attribute = Regex("""([\w:-]+)\s*=\s*(["'])(.*?)\2""", RegexOption.DOT_MATCHES_ALL)
private fun attributes(tag: String) = attribute.findAll(tag).associate { it.groupValues[1] to it.groupValues[3] }

internal fun idsFields(page: URI, html: String, site: CampusWebSite = CampusWebSite.ACADEMIC): Map<String, String> {
    val service = campusIdsService(page, site) ?: throw IOException("Unexpected school sign-in page")
    val form = forms.findAll(html).singleOrNull { attributes(it.groupValues[1])["id"] == "casLoginForm" }
        ?: throw IOException("IDS sign-in form changed")
    val attrs = attributes(form.groupValues[1])
    val action = attrs["action"]?.replace("&amp;", "&")?.takeIf { it.isNotEmpty() }?.let {
        try {
            // URI.resolve treats a query-only reference as relative to the parent directory.
            page.resolve(if (it.startsWith('?')) page.rawPath + it else it)
        } catch (_: IllegalArgumentException) { null }
    }
    if (action == null || campusIdsService(action, site) != service || !attrs["method"].equals("post", true)) {
        throw IOException("IDS sign-in form changed")
    }
    val elements = inputs.findAll(form.groupValues[2]).map { attributes(it.groupValues[1]) }.toList()
    val extraInput = elements.any {
        val name = it["name"] ?: return@any false
        name == "captchaResponse" || name !in setOf("username", "password") &&
            it["type"] !in setOf("hidden", "submit") && !(it["type"] == "checkbox" && name == "rememberMe")
    }
    if (elements.none { it["name"] == "username" && it["type"] == "text" } ||
        elements.none { it["name"] == "password" && it["type"] == "password" } ||
        extraInput
    ) throw CampusSignInException("The school requires additional verification")
    val hidden = elements.filter { it["type"] == "hidden" && it.containsKey("name") }
        .associate { it.getValue("name") to it["value"].orEmpty() }
    if (hidden.keys != setOf("lt", "dllt", "execution", "_eventId", "rmShown") ||
        hidden["lt"].isNullOrEmpty() || hidden["execution"].isNullOrEmpty()) throw IOException("IDS sign-in form changed")
    return hidden
}

internal fun campusCallback(location: String, site: CampusWebSite): URI? {
    val uri = try { URI(location) } catch (_: java.net.URISyntaxException) { return null }
    if (uri.rawUserInfo != null || uri.rawFragment != null) return null
    val target = site.upgradeCallback(uri)?.let(::URI) ?: uri
    val query = site.callbackQuery(target) ?: return null
    if (!query.startsWith("ticket=") || '&' in query || ';' in query ||
        URLDecoder.decode(query.substringAfter('='), "UTF-8").isBlank()) return null
    return target
}
