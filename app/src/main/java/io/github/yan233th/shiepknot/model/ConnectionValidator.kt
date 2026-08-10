package io.github.yan233th.shiepknot.model

object ConnectionValidator {
    fun validate(server: String, username: String, password: String): Result<ConnectionConfig> {
        val normalizedServer = server.trim()
        val normalizedUsername = username.trim()
        // Password is only trimmed at the edges; interior spaces are kept.
        val normalizedPassword = password.trim()

        if (normalizedServer.isEmpty()) {
            return Result.failure(IllegalArgumentException("请填写 VPN 服务器"))
        }
        if (normalizedServer.contains(Regex("\\s"))) {
            return Result.failure(IllegalArgumentException("服务器地址不能包含空白字符"))
        }
        if (normalizedUsername.isEmpty()) {
            return Result.failure(IllegalArgumentException("请填写用户名"))
        }
        if (normalizedPassword.isEmpty()) {
            return Result.failure(IllegalArgumentException("请填写密码"))
        }
        return Result.success(
            ConnectionConfig(
                server = normalizedServer,
                username = normalizedUsername,
                password = normalizedPassword,
            ),
        )
    }
}
