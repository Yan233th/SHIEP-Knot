package io.github.yan233th.shiepknot.config

import android.content.Context
import android.content.SharedPreferences
import io.github.yan233th.shiepknot.model.ConnectionConfig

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

    fun load(): ConnectionConfig {
        val record = credentials.all
        // Older releases stored only the password here. Their identity is read
        // from the old preferences until the next successful save.
        val identity = if (KEY_SERVER in record) record else legacySettings.all
        return ConnectionConfig(
            server = identity[KEY_SERVER] as? String ?: "",
            username = identity[KEY_USERNAME] as? String ?: "",
            password = passwordStore.load(record),
        )
    }

    fun save(config: ConnectionConfig) {
        val editor = credentials.edit()
            .putString(KEY_SERVER, config.server)
            .putString(KEY_USERNAME, config.username)
        passwordStore.writeTo(editor, config.password)
        editor.apply()
    }

    fun hasCompleteConfig(): Boolean {
        val config = load()
        return config.server.isNotEmpty() &&
            config.username.isNotEmpty() &&
            config.password.isNotEmpty()
    }

    private companion object {
        const val KEY_SERVER = "server"
        const val KEY_USERNAME = "username"
    }
}
