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

    /** Null keeps the existing encrypted record, but only for the same user. */
    fun save(server: String, username: String, newPassword: String?): ConnectionConfig {
        val hasPassword = newPassword?.isNotBlank() ?: readProfile().let {
            it.username == username.trim() && it.hasPassword
        }
        val config = ConnectionValidator.forSettings(server, username, hasPassword).getOrThrow()
        val editor = credentials.edit()
            .putString(KEY_SERVER, config.server)
            .putString(KEY_USERNAME, config.username)
        if (newPassword != null) passwordStore.writeTo(editor, newPassword.trim())
        editor.apply()
        return config
    }

    private companion object {
        const val KEY_SERVER = "server"
        const val KEY_USERNAME = "username"
    }
}
