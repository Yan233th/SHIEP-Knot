package io.github.yan233th.shiepknot.campus

import java.net.URI

internal enum class CampusWebSite(val entry: String) {
    EHALL(EHALL_URL),
    ACADEMIC(ACADEMIC_SIGN_IN_URL),
    ENERGY(ENERGY_URL),
    ;

    private val origin = URI(entry)

    fun allows(address: URI, mainFrame: Boolean = true): Boolean =
        address.hasOrigin("https", IDS_HOST) || isServicePage(address) ||
            (this == EHALL && !mainFrame && ehallResources.any { address.hasOrigin("https", it) })

    fun isServicePage(address: URI): Boolean = address.hasOrigin(origin.scheme, origin.host)

    fun needsFullDocument(address: URI, mainFrame: Boolean, method: String): Boolean =
        this == ACADEMIC && mainFrame && method == "GET" && address == academicHome

    fun isIdsLogin(address: URI): Boolean = campusIdsService(address, this) != null

    fun isCallback(address: URI): Boolean = isServicePage(address) &&
        (address.rawPath == origin.rawPath || this == ENERGY && address.rawPath.isEmpty())

    fun upgradeNavigation(address: URI, redirect: Boolean): String? {
        // eHall redirects the main page back to HTTP after sign-in.
        if (this == EHALL && redirect && address.hasOrigin("http", origin.host)) {
            return "https://${origin.host}${address.rawPath}" +
                (address.rawQuery?.let { "?$it" } ?: "") + (address.rawFragment?.let { "#$it" } ?: "")
        }
        return upgradeCallback(address)
    }

    fun upgradeCallback(address: URI): String? {
        if (this != ACADEMIC || !address.hasOrigin("http", EAMS_HOST) ||
            address.rawPath != "/eams/login.action") return null
        return ACADEMIC_SIGN_IN_URL + (address.rawQuery?.let { "?$it" } ?: "")
    }
}

internal enum class AcademicSignOut {
    IDLE, EAMS, IDS, COMPLETE;

    fun next(address: URI?, method: String, redirect: Boolean, gesture: Boolean): AcademicSignOut {
        if (address == null || method != "GET" || address.rawFragment != null) return IDLE
        return when {
            !redirect && gesture && address.hasOrigin("https", EAMS_HOST) &&
                address.rawPath == "/eams/logout.action" -> EAMS
            this == EAMS && redirect && address.hasOrigin("https", IDS_HOST) &&
                address.rawPath == "/authserver/logout" -> IDS
            this == IDS && redirect && address.rawQuery == null && address.rawPath == "/authserver/login" &&
                (address.hasOrigin("http", IDS_HOST) || address.hasOrigin("https", IDS_HOST)) -> COMPLETE
            else -> IDLE
        }
    }
}

private val ehallResources = listOf("ucp.shiep.edu.cn", "work.shiep.edu.cn", "light.shiep.edu.cn")

private fun URI.hasOrigin(expectedScheme: String, expectedHost: String): Boolean =
    scheme.equals(expectedScheme, ignoreCase = true) &&
        host.equals(expectedHost, ignoreCase = true) &&
        rawUserInfo == null && (port == -1 || port == if (expectedScheme == "https") 443 else 80)

internal val academicHome: URI = URI("https://$EAMS_HOST/eams/home.action")
