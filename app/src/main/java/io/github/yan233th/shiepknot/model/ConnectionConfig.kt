package io.github.yan233th.shiepknot.model

/** Never put credentials in Intent extras, logs, or saved Compose state. */
data class CampusAccount(
    val username: String,
    val password: String,
) {
    override fun toString() = "CampusAccount([redacted])"
}

/** The VPN server is optional until the user starts a tunnel. */
data class ConnectionConfig(val server: String, val account: CampusAccount)
