package io.github.yan233th.shiepknot.campus

import java.io.IOException
import java.net.URI

internal class CampusSignInException(message: String) : IOException(message)

private val forms = Regex("""<form\b([^>]*)>(.*?)</form\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val inputs = Regex("""<input\b([^>]*)>""", RegexOption.IGNORE_CASE)
private val attribute = Regex("""([\w:-]+)\s*=\s*(["'])(.*?)\2""", RegexOption.DOT_MATCHES_ALL)
private fun attributes(tag: String) = attribute.findAll(tag).associate { it.groupValues[1] to it.groupValues[3] }

internal fun idsFields(page: URI, html: String, renew: Boolean = false): Map<String, String> {
    val service = campusIdsService(page, renew) ?: throw IOException("Unexpected school sign-in page")
    val form = forms.findAll(html).singleOrNull { attributes(it.groupValues[1])["id"] == "casLoginForm" }
        ?: throw IOException("IDS sign-in form changed")
    val attrs = attributes(form.groupValues[1])
    val action = attrs["action"]?.replace("&amp;", "&")?.takeIf { it.isNotEmpty() }?.let {
        try {
            // URI.resolve treats a query-only reference as relative to the parent directory.
            page.resolve(if (it.startsWith('?')) page.rawPath + it else it)
        } catch (_: IllegalArgumentException) { null }
    }
    if (action == null || campusIdsService(action, renew) != service || !attrs["method"].equals("post", true)) {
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
