package io.github.yan233th.shiepknot.model

/**
 * Immutable connection snapshot used to start a tunnel session.
 * Never place [password] in Intent extras, logs, or saved Compose state.
 */
data class ConnectionConfig(
    val server: String,
    val username: String,
    val password: String,
)
