package io.github.yan233th.shiepknot.config

import android.content.SharedPreferences
import io.github.yan233th.shiepknot.model.CampusAccount
import io.github.yan233th.shiepknot.model.ConnectionConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.KeyStoreException
import javax.crypto.KeyGenerator

class AppSettingsTest {
    private val credentials = StringPreferences()
    private val legacy = StringPreferences(mapOf("server" to "old.example", "username" to "old-user"))
    private val key = KeyGenerator.getInstance("AES").generateKey()
    private var keyAvailable = true
    private val passwords = SecurePasswordStore {
        if (!keyAvailable) throw KeyStoreException("Temporarily unavailable")
        key
    }
    private val settings = AppSettings(credentials, legacy, passwords)
    private val old = ConnectionConfig("old.example", CampusAccount("old-user", "old value"))
    private val new = ConnectionConfig("new.example", CampusAccount("new-user", "new value"))

    private fun seedLegacyPassword() {
        val editor = credentials.edit()
        passwords.writeTo(editor, old.account.password)
        editor.apply()
    }

    @Test
    fun firstSaveUpgradesLegacyCredentialsInOneEdit() {
        seedLegacyPassword()
        assertEquals(old, settings.load())
        settings.save(new)
        assertEquals(2, credentials.appliedEdits)
        assertEquals(0, legacy.appliedEdits)
        assertEquals(new, settings.load())
    }

    @Test
    fun emptyServerDoesNotRestoreTheLegacyIdentity() {
        val accountOnly = new.copy(server = "")
        settings.save(accountOnly)
        assertEquals(accountOnly, settings.load())
    }

    @Test
    fun failedEncryptionPreservesBothLegacyAndUpgradedRecords() {
        seedLegacyPassword()
        for (prior in listOf(old, new)) {
            if (prior == new) settings.save(new)
            val before = credentials.all
            keyAvailable = false
            assertThrows(KeyStoreException::class.java) {
                settings.save(ConnectionConfig("third.example", CampusAccount("third-user", "third value")))
            }
            assertEquals(before, credentials.all)
            keyAvailable = true
            assertEquals(prior, settings.load())
        }
    }

    @Test
    fun transientKeyFailureLeavesPasswordAvailableForRetry() {
        seedLegacyPassword()
        keyAvailable = false
        assertEquals(old.copy(account = old.account.copy(password = "")), settings.load())
        keyAvailable = true
        assertEquals(old, settings.load())
    }
}

/** Only string records are supported. Edits become visible together on apply. */
private class StringPreferences(initial: Map<String, String> = emptyMap()) : SharedPreferences {
    private val values = initial.toMutableMap()
    var appliedEdits = 0
        private set

    override fun getAll(): Map<String, *> = values.toMap()
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val pending = mutableMapOf<String, String>()

        override fun putString(key: String, value: String?): SharedPreferences.Editor {
            pending[key] = requireNotNull(value)
            return this
        }

        override fun apply() {
            values.putAll(pending)
            appliedEdits++
        }

        override fun putStringSet(key: String?, values: Set<String>?): SharedPreferences.Editor = unsupported()
        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = unsupported()
        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = unsupported()
        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = unsupported()
        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = unsupported()
        override fun remove(key: String?): SharedPreferences.Editor = unsupported()
        override fun clear(): SharedPreferences.Editor = unsupported()
        override fun commit(): Boolean = unsupported()
    }

    override fun getString(key: String?, defValue: String?): String? = unsupported()
    override fun getStringSet(key: String?, defValues: Set<String>?): Set<String>? = unsupported()
    override fun getInt(key: String?, defValue: Int): Int = unsupported()
    override fun getLong(key: String?, defValue: Long): Long = unsupported()
    override fun getFloat(key: String?, defValue: Float): Float = unsupported()
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = unsupported()
    override fun contains(key: String?): Boolean = unsupported()
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?): Unit = unsupported()
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?): Unit = unsupported()

    private fun unsupported(): Nothing = throw UnsupportedOperationException()
}
