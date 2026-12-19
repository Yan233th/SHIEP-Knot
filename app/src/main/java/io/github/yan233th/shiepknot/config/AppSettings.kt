package io.github.yan233th.shiepknot.config

import android.content.Context
import android.content.SharedPreferences
import io.github.yan233th.shiepknot.model.ConnectionConfig
import io.github.yan233th.shiepknot.model.ConnectionValidator

class AppSettings internal constructor(
    private val credentials: SharedPreferences,
    private val legacySettings: SharedPreferences,
    private val passwordStore: SecurePasswordStore,
) {
    constructor(context: Context) : this(
        context.getSharedPreferences("shiepknot_secure_password", Context.MODE_PRIVATE),
        context.getSharedPreferences("shiepknot_settings", Context.MODE_PRIVATE),
        SecurePasswordStore(),
    )

    fun readProfile(): ConnectionConfig = profile(credentials.all)

    fun readPassword(username: String): String {
        val record = credentials.all
        if (username.isBlank() || profile(record).username != username) return ""
        return passwordStore.load(record)
    }

    private fun profile(record: Map<String, *>): ConnectionConfig {
        // Older releases stored only the password here. Their identity is read
        // from the old preferences until the next successful save.
        val identity = if (KEY_SERVER in record) record else legacySettings.all
        return ConnectionConfig(
            server = identity[KEY_SERVER] as? String ?: "",
            username = identity[KEY_USERNAME] as? String ?: "",
            hasPassword = passwordStore.isStored(record),
        )
    }

    /** Null leaves the password untouched for the same user. An empty string explicitly clears it. */
    fun save(server: String, username: String, newPassword: String?): ConnectionConfig {
        val current = readProfile()
        val name = username.trim()
        val config = if (newPassword.isNullOrEmpty() && (name.isEmpty() || name == current.username)) {
            ConnectionConfig(
                server = ConnectionValidator.forServer(server).getOrThrow(),
                username = name,
                hasPassword = name.isNotEmpty() && newPassword == null && current.hasPassword,
            )
        } else {
            ConnectionValidator.forSettings(server, name, !newPassword.isNullOrBlank()).getOrThrow()
        }
        val editor = credentials.edit()
        if (!config.hasPassword) editor.clear()
        editor.putString(KEY_SERVER, config.server)
        if (name.isNotEmpty()) editor.putString(KEY_USERNAME, name)
        if (!newPassword.isNullOrEmpty()) passwordStore.writeTo(editor, newPassword.trim())
        editor.apply()
        if (name.isEmpty() && current.username.isNotEmpty()) legacySettings.edit().clear().apply()
        return config
    }

    internal fun removeAccount(account: String) {
        val current = readProfile()
        require(account.isNotBlank() && current.username == account)
        // Keep the server marker so a legacy account cannot reappear, even after an upgrade.
        check(credentials.edit().clear().putString(KEY_SERVER, current.server).commit())
        check(legacySettings.edit().clear().commit())
    }

    private companion object {
        const val KEY_SERVER = "server"
        const val KEY_USERNAME = "username"
    }
}
