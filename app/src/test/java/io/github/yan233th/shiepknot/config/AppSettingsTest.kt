package io.github.yan233th.shiepknot.config

import android.content.SharedPreferences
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
    private var keyAccesses = 0
    private val passwords = SecurePasswordStore {
        keyAccesses++
        if (!keyAvailable) throw KeyStoreException("Temporarily unavailable")
        key
    }
    private val settings = AppSettings(credentials, legacy, passwords)
    private val old = ConnectionConfig("old.example", "old-user", true)
    private val new = ConnectionConfig("new.example", "new-user", true)

    private fun seedLegacyPassword() {
        val editor = credentials.edit()
        passwords.writeTo(editor, "old value")
        editor.apply()
    }

    @Test
    fun forgettingThePasswordNeedsNoKeyAndKeepsServerAndIdentity() {
        seedLegacyPassword()
        keyAccesses = 0
        keyAvailable = false
        assertEquals(old.copy(hasPassword = false), settings.save(old.server, old.username, ""))
        assertEquals(old.copy(hasPassword = false), settings.readProfile())
        assertEquals(setOf("server", "username"), credentials.all.keys)
        assertEquals("", settings.readPassword(old.username))
        assertEquals(0, keyAccesses)
        settings.save("", old.username, null)
        assertEquals(ConnectionConfig("", old.username, false), settings.readProfile())
        keyAvailable = true
        settings.save("", old.username, "replacement")
        assertEquals("replacement", settings.readPassword(old.username))
    }

    @Test
    fun clearingTheUsernameDropsThePasswordAndRetiresTheLegacyIdentity() {
        seedLegacyPassword()
        keyAccesses = 0
        keyAvailable = false
        val cleared = ConnectionConfig(new.server, "", false)
        assertEquals(cleared, settings.save(new.server, "  ", null))
        assertEquals(mapOf("server" to new.server), credentials.all)
        assertEquals(emptyMap<String, String>(), legacy.all)
        assertEquals(cleared, AppSettings(credentials, legacy, passwords).readProfile())
        assertEquals(0, keyAccesses)
    }

    @Test
    fun invalidEditsCannotAccidentallyClearTheSavedPassword() {
        seedLegacyPassword()
        val before = credentials.all
        assertThrows(IllegalArgumentException::class.java) { settings.save("bad server", old.username, "") }
        assertThrows(IllegalArgumentException::class.java) { settings.save("", old.username, "  ") }
        assertThrows(IllegalArgumentException::class.java) { settings.save("", "", "orphan") }
        assertEquals(before, credentials.all)
        assertEquals(old, settings.readProfile())
    }

    @Test
    fun removingAnAccountPreservesOnlyTheServerAndRetiresTheLegacyRecord() {
        seedLegacyPassword()
        settings.save(new.server, new.username, "new value")
        assertThrows(IllegalArgumentException::class.java) { settings.removeAccount(old.username) }
        assertEquals("new value", settings.readPassword(new.username))
        settings.removeAccount(new.username)
        val reopened = AppSettings(credentials, legacy, passwords)
        assertEquals(ConnectionConfig(new.server, "", false), reopened.readProfile())
        assertEquals(mapOf("server" to new.server), credentials.all)
        assertEquals(emptyMap<String, String>(), legacy.all)
        assertThrows(IllegalArgumentException::class.java) { reopened.save("bad server", "", null) }
        assertEquals(ConnectionConfig("", "", false), reopened.save("", "", null))
        assertEquals("", reopened.readPassword(new.username))
    }

    @Test
    fun firstSaveUpgradesLegacyCredentialsInOneEdit() {
        seedLegacyPassword()
        assertEquals(old, settings.readProfile())
        assertEquals("old value", settings.readPassword(old.username))
        settings.save(new.server, new.username, "  new value  ")
        assertEquals(2, credentials.appliedEdits)
        assertEquals(0, legacy.appliedEdits)
        assertEquals(new, settings.readProfile())
        assertEquals("new value", settings.readPassword(new.username))
    }

    @Test
    fun emptyServerDoesNotRestoreTheLegacyIdentity() {
        val accountOnly = new.copy(server = "")
        settings.save(accountOnly.server, accountOnly.username, "new value")
        assertEquals(accountOnly, settings.readProfile())
    }

    @Test
    fun failedEncryptionPreservesBothLegacyAndUpgradedRecords() {
        seedLegacyPassword()
        for (prior in listOf(old, new)) {
            if (prior == new) settings.save(new.server, new.username, "new value")
            val before = credentials.all
            keyAvailable = false
            assertThrows(KeyStoreException::class.java) {
                settings.save("third.example", "third-user", "third value")
            }
            assertEquals(before, credentials.all)
            keyAvailable = true
            assertEquals(prior, settings.readProfile())
            assertEquals(if (prior == old) "old value" else "new value", settings.readPassword(prior.username))
        }
    }

    @Test
    fun transientKeyFailureLeavesPasswordAvailableForRetry() {
        seedLegacyPassword()
        keyAvailable = false
        assertEquals("", settings.readPassword(old.username))
        keyAvailable = true
        assertEquals("old value", settings.readPassword(old.username))
    }

    @Test
    fun profileAndServerEditsLeaveTheKeyAndEncryptedPasswordAlone() {
        seedLegacyPassword()
        val encrypted = credentials.all
        keyAccesses = 0
        keyAvailable = false
        assertEquals(old, settings.readProfile())
        settings.save(new.server, old.username, null)
        settings.save("", old.username, null)
        assertEquals(old.copy(server = ""), settings.readProfile())
        assertEquals(0, keyAccesses)
        assertEquals(encrypted, credentials.all.filterKeys { it in encrypted })
        keyAvailable = true
        assertEquals("old value", settings.readPassword(old.username))
    }

    @Test
    fun changingAccountsCannotReuseOrRevealThePreviousPassword() {
        seedLegacyPassword()
        keyAccesses = 0
        for (password in listOf(null, "", "   ")) {
            assertThrows(IllegalArgumentException::class.java) { settings.save("", new.username, password) }
        }
        assertEquals("", settings.readPassword(new.username))
        assertEquals(0, keyAccesses)
        assertEquals(old, settings.readProfile())
        settings.save("", new.username, "new value")
        assertEquals("", settings.readPassword(old.username))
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
        private var clear = false

        override fun putString(key: String, value: String?): SharedPreferences.Editor {
            pending[key] = requireNotNull(value)
            return this
        }

        override fun apply() {
            if (clear) values.clear()
            values.putAll(pending)
            appliedEdits++
        }

        override fun putStringSet(key: String?, values: Set<String>?): SharedPreferences.Editor = unsupported()
        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = unsupported()
        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = unsupported()
        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = unsupported()
        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = unsupported()
        override fun remove(key: String?): SharedPreferences.Editor = unsupported()
        override fun clear(): SharedPreferences.Editor = apply { clear = true }
        override fun commit(): Boolean {
            apply()
            return true
        }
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
