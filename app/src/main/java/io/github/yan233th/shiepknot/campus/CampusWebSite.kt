package io.github.yan233th.shiepknot.campus

import java.net.URI

internal enum class CampusWebSite(val entry: String, val home: String = entry) {
    ACADEMIC(ACADEMIC_SIGN_IN_URL, home = academicHome.toString()),
    ENERGY(ENERGY_URL),
    EPAY(EPAY_CAS_LOGIN, home = EPAY_HOME),
    ;

    private val origin = URI(entry)

    fun allows(address: URI): Boolean =
        address.hasOrigin("https", IDS_HOST) || isServicePage(address)

    fun isServicePage(address: URI): Boolean = address.hasOrigin(origin.scheme, origin.host)

    fun needsFullDocument(address: URI, mainFrame: Boolean, method: String): Boolean =
        this == ACADEMIC && mainFrame && method == "GET" && address == academicHome

    fun isIdsLogin(address: URI): Boolean = campusIdsService(address, this) != null

    fun callbackQuery(address: URI): String? {
        if (!isServicePage(address)) return null
        val query = address.rawQuery ?: return null
        return when (this) {
            ACADEMIC -> query.takeIf { address.rawPath == origin.rawPath }
            ENERGY -> query.takeIf { address.rawPath.isEmpty() || address.rawPath == origin.rawPath }
            EPAY -> query.takeIf {
                address.rawPath == epayCasService.rawPath && it.startsWith("${epayCasService.rawQuery}&")
            }?.substringAfter('&')
        }
    }

    fun upgradeCallback(address: URI): String? {
        if (this != ACADEMIC || !address.hasOrigin("http", EAMS_HOST) ||
            address.rawPath != "/eams/login.action") return null
        return ACADEMIC_SIGN_IN_URL + (address.rawQuery?.let { "?$it" } ?: "")
    }

    fun upgradeNavigation(address: URI, mainFrame: Boolean, method: String, redirect: Boolean): String? {
        if (!mainFrame || method != "GET") return null
        // EAMS can redirect to the plain HTTP version of the IDS landing page.
        if (this == ACADEMIC && redirect && address.hasOrigin("http", IDS_HOST) &&
            address.rawPath == "/authserver/login" && address.rawQuery == null && address.rawFragment == null) {
            return "https://$IDS_HOST/authserver/login"
        }
        return upgradeCallback(address)
    }
}

private fun URI.hasOrigin(expectedScheme: String, expectedHost: String): Boolean =
    scheme.equals(expectedScheme, ignoreCase = true) &&
        host.equals(expectedHost, ignoreCase = true) &&
        rawUserInfo == null && (port == -1 || port == if (expectedScheme == "https") 443 else 80)

internal val academicHome: URI = URI("https://$EAMS_HOST/eams/home.action")
