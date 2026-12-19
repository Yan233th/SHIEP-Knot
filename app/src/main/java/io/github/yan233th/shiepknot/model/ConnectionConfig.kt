package io.github.yan233th.shiepknot.model

internal const val DEFAULT_VPN_SERVER = "vpn.shiep.edu.cn"

/** An empty server follows the campus default. No plaintext password in UI or pending requests. */
data class ConnectionConfig(
    val server: String,
    val username: String,
    val hasPassword: Boolean,
) {
    val effectiveServer: String get() = server.ifBlank { DEFAULT_VPN_SERVER }

    override fun toString() = "ConnectionConfig([redacted])"
}
