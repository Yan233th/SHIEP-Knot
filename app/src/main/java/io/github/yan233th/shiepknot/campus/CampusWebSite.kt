package io.github.yan233th.shiepknot.campus

import java.net.URI

internal enum class CampusWebSite(val entry: String) {
    ACADEMIC(ACADEMIC_SIGN_IN_URL),
    ENERGY(ENERGY_URL),
    ;

    private val origin = URI(entry)

    fun allows(address: URI): Boolean =
        address.hasOrigin("https", IDS_HOST) || isServicePage(address)

    fun isServicePage(address: URI): Boolean = address.hasOrigin(origin.scheme, origin.host)

    fun needsFullDocument(address: URI, mainFrame: Boolean, method: String): Boolean =
        this == ACADEMIC && mainFrame && method == "GET" && address == academicHome

    fun isIdsLogin(address: URI): Boolean =
        campusIdsService(address, renew = this == ENERGY) != null

    fun upgradeCallback(address: URI): String? {
        if (this != ACADEMIC || !address.hasOrigin("http", EAMS_HOST) ||
            address.rawPath != "/eams/login.action") return null
        return ACADEMIC_SIGN_IN_URL + (address.rawQuery?.let { "?$it" } ?: "")
    }

    private fun URI.hasOrigin(expectedScheme: String, expectedHost: String): Boolean =
        scheme.equals(expectedScheme, ignoreCase = true) &&
            host.equals(expectedHost, ignoreCase = true) &&
            rawUserInfo == null && (port == -1 || port == if (expectedScheme == "https") 443 else 80)
}

internal val academicHome: URI = URI("https://$EAMS_HOST/eams/home.action")
