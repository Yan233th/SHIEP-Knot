package io.github.yan233th.shiepknot.campus

import java.io.IOException
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection

/** One exchange. The caller owns cookies and decides whether to follow a redirect. */
internal class CampusReply(val status: Int, val body: String = "", val location: String? = null)

internal fun HttpsURLConnection.campusRequest(fields: Map<String, String>?, maxBytes: Int): CampusReply {
    instanceFollowRedirects = false
    useCaches = false
    setRequestProperty("User-Agent", "SHIEP-Knot")
    if (fields != null) {
        val body = fields.entries.joinToString("&") { encode(it.key) + "=" + encode(it.value) }
            .toByteArray(Charsets.UTF_8)
        requestMethod = "POST"
        doOutput = true
        setFixedLengthStreamingMode(body.size)
        setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        try { outputStream.use { it.write(body) } } finally { body.fill(0) }
    }
    val status = responseCode
    if (status != 200) return CampusReply(status, location = getHeaderField("Location"))
    val bytes = inputStream.use { it.readNBytes(maxBytes + 1) }
    if (bytes.size > maxBytes) throw IOException("Campus response too large")
    return CampusReply(status, bytes.toString(Charsets.UTF_8))
}

private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
