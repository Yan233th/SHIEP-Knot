package io.github.yan233th.shiepknot.model

object ConnectionValidator {
    fun forVpn(config: ConnectionConfig): Result<ConnectionConfig> {
        if (config.server.isBlank()) {
            return Result.failure(IllegalArgumentException("VPN server is required"))
        }
        return forSettings(config.server, config.account.username, config.account.password)
    }

    fun forSettings(server: String, username: String, password: String): Result<ConnectionConfig> {
        val normalizedServer = server.trim()
        val normalizedUsername = username.trim()
        // Password is only trimmed at the edges; interior spaces are kept.
        val normalizedPassword = password.trim()

        if (normalizedServer.contains(Regex("\\s"))) {
            return Result.failure(IllegalArgumentException("Server must not contain whitespace"))
        }
        if (normalizedUsername.isEmpty()) {
            return Result.failure(IllegalArgumentException("Username is required"))
        }
        if (normalizedPassword.isEmpty()) {
            return Result.failure(IllegalArgumentException("Password is required"))
        }
        return Result.success(ConnectionConfig(normalizedServer, CampusAccount(normalizedUsername, normalizedPassword)))
    }
}
