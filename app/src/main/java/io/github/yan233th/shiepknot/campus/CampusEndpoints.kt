package io.github.yan233th.shiepknot.campus

internal const val EAMS_HOST = "jw.shiep.edu.cn"
private const val ACADEMIC_SIGN_IN = "$EAMS_HOST/eams/login.action"
internal const val ACADEMIC_SIGN_IN_URL = "https://$ACADEMIC_SIGN_IN"

// IDS registers this exact CAS service identifier. Network requests to EAMS use HTTPS.
internal const val ACADEMIC_CAS_SERVICE = "http://$ACADEMIC_SIGN_IN"
