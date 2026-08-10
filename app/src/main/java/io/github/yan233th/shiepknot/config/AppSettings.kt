package io.github.yan233th.shiepknot.config

import android.content.Context
import io.github.yan233th.shiepknot.model.ConnectionConfig

/** Non-secret preferences plus Keystore-backed password. */
class AppSettings(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val passwordStore = SecurePasswordStore(appContext)

    fun load(): ConnectionConfig {
        return ConnectionConfig(
            server = prefs.getString(KEY_SERVER, "").orEmpty(),
            username = prefs.getString(KEY_USERNAME, "").orEmpty(),
            password = runCatching { passwordStore.load() }.getOrDefault(""),
        )
    }

    fun save(config: ConnectionConfig) {
        prefs.edit()
            .putString(KEY_SERVER, config.server)
            .putString(KEY_USERNAME, config.username)
            .apply()
        passwordStore.save(config.password)
    }

    fun hasCompleteConfig(): Boolean {
        val config = load()
        return config.server.isNotEmpty() &&
            config.username.isNotEmpty() &&
            config.password.isNotEmpty()
    }

    private companion object {
        const val PREFS_NAME = "shiepknot_settings"
        const val KEY_SERVER = "server"
        const val KEY_USERNAME = "username"
    }
}
