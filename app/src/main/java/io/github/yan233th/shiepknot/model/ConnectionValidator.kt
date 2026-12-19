package io.github.yan233th.shiepknot.model

object ConnectionValidator {
    fun forVpn(config: ConnectionConfig): Result<ConnectionConfig> {
        if (config.server.isBlank()) {
            return Result.failure(IllegalArgumentException("VPN server is required"))
        }
        return forSettings(config.server, config.username, config.hasPassword)
    }

    fun forServer(server: String): Result<String> {
        val normalized = server.trim()
        if (normalized.contains(Regex("\\s"))) {
            return Result.failure(IllegalArgumentException("Server must not contain whitespace"))
        }
        return Result.success(normalized)
    }

    fun forSettings(server: String, username: String, hasPassword: Boolean): Result<ConnectionConfig> {
        val normalizedServer = forServer(server).getOrElse { return Result.failure(it) }
        val normalizedUsername = username.trim()
        if (normalizedUsername.isEmpty()) {
            return Result.failure(IllegalArgumentException("Username is required"))
        }
        if (!hasPassword) {
            return Result.failure(IllegalArgumentException("Password is required"))
        }
        return Result.success(ConnectionConfig(normalizedServer, normalizedUsername, hasPassword))
    }
}
