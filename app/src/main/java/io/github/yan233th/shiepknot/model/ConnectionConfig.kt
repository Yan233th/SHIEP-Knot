package io.github.yan233th.shiepknot.model

/** The VPN server is optional until the user starts a tunnel. No plaintext in UI or pending requests. */
data class ConnectionConfig(
    val server: String,
    val username: String,
    val hasPassword: Boolean,
) {
    override fun toString() = "ConnectionConfig([redacted])"
}
