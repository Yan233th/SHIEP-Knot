package io.github.yan233th.shiepknot.schedule

import io.github.yan233th.shiepknot.campus.ACADEMIC_CAS_SERVICE
import java.io.IOException
import java.net.URI
import java.net.URLDecoder

internal const val IDS_HOST = "ids.shiep.edu.cn"

private fun isAcademicLogin(uri: URI): Boolean {
    if (uri.scheme != "https" || uri.host != IDS_HOST || uri.port !in setOf(-1, 443) ||
        uri.rawUserInfo != null || uri.rawFragment != null || uri.rawPath != "/authserver/login") return false
    val query = uri.rawQuery ?: return false
    if (!query.startsWith("service=") || '&' in query) return false
    return URLDecoder.decode(query.substringAfter('='), "UTF-8") == ACADEMIC_CAS_SERVICE
}

private val forms = Regex("""<form\b([^>]*)>(.*?)</form\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val inputs = Regex("""<input\b([^>]*)>""", RegexOption.IGNORE_CASE)
private val attribute = Regex("""([\w:-]+)\s*=\s*(["'])(.*?)\2""", RegexOption.DOT_MATCHES_ALL)
private fun attributes(tag: String) = attribute.findAll(tag).associate { it.groupValues[1] to it.groupValues[3] }

internal fun academicIdsFields(page: URI, html: String): Map<String, String> {
    if (!isAcademicLogin(page)) throw IOException("Unexpected academic sign-in page")
    val form = forms.findAll(html).singleOrNull { attributes(it.groupValues[1])["id"] == "casLoginForm" }
        ?: throw IOException("Academic sign-in form changed")
    val attrs = attributes(form.groupValues[1])
    val action = attrs["action"]?.takeIf { it.isNotEmpty() }?.let {
        try {
            // URI.resolve treats a query-only reference as relative to the parent directory.
            page.resolve(if (it.startsWith('?')) page.rawPath + it else it)
        } catch (_: IllegalArgumentException) { null }
    }
    if (action == null || !isAcademicLogin(action) || !attrs["method"].equals("post", true)) {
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
