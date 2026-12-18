package io.github.yan233th.shiepknot.campus

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

internal const val IDS_HOST = "ids.shiep.edu.cn"
internal const val ENERGY_HOST = "10.50.2.206"
internal const val ENERGY_URL = "http://$ENERGY_HOST/"
internal const val EAMS_HOST = "jw.shiep.edu.cn"
private const val ACADEMIC_SIGN_IN = "$EAMS_HOST/eams/login.action"
internal const val ACADEMIC_SIGN_IN_URL = "https://$ACADEMIC_SIGN_IN"

// IDS registers this exact CAS service identifier. Network requests to EAMS use HTTPS.
internal const val ACADEMIC_CAS_SERVICE = "http://$ACADEMIC_SIGN_IN"

private const val EPAY = "https://epay.shiep.edu.cn"
internal const val EPAY_URL = "$EPAY/plat/pay"
internal val epayLoginChoice = URI("$EPAY/plat/login?synAccessSource=h5&loginFrom=h5&type=login")
private const val EPAY_TRANSIT = "$EPAY/plat/?name=loginTransit"
internal const val EPAY_CAS_LOGIN = "$EPAY/berserker-auth/cas/login/wisedu?targetUrl=$EPAY_TRANSIT"
// The registered ePay service already has a query. IDS appends the ticket to it.
internal val epayCasService = URI("$EPAY/berserker-auth/cas/callback/wisedu?redirectUrl=" +
    URLEncoder.encode(EPAY_TRANSIT, "UTF-8"))

internal fun campusIdsService(uri: URI, site: CampusWebSite): String? {
    if (uri.scheme != "https" || uri.host != IDS_HOST || uri.port !in setOf(-1, 443) ||
        uri.rawUserInfo != null || uri.rawFragment != null || uri.rawPath != "/authserver/login") return null
    val parameters = uri.rawQuery?.split('&') ?: return null
    if (site == CampusWebSite.ENERGY) {
        if (parameters.size != 2 || "renew=true" !in parameters) return null
    } else if (parameters.size != 1) return null
    val registered = parameters.singleOrNull { it.startsWith("service=") } ?: return null
    val service = URLDecoder.decode(registered.substringAfter('='), "UTF-8")
    return service.takeIf {
        when (site) {
            CampusWebSite.ACADEMIC -> it == ACADEMIC_CAS_SERVICE
            CampusWebSite.ENERGY -> it == ENERGY_URL || it == "http://$ENERGY_HOST:80/"
            CampusWebSite.EPAY -> it == epayCasService.toString()
        }
    }
}
