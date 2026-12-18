package io.github.yan233th.shiepknot.config

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.KeyStoreException
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * App-private AES-GCM password storage backed by Android Keystore.
 * Ciphertext and IV live in ordinary preferences; the key never leaves the Keystore.
 */
internal class SecurePasswordStore(
    private val getKey: (createIfMissing: Boolean) -> SecretKey = ::passwordKey,
) {
    fun writeTo(editor: SharedPreferences.Editor, password: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getKey(true))
        val ciphertext = cipher.doFinal(password.toByteArray(Charsets.UTF_8))
        editor.putString(KEY_CIPHERTEXT, Base64.getEncoder().encodeToString(ciphertext))
            .putString(KEY_IV, Base64.getEncoder().encodeToString(cipher.iv))
    }

    fun isStored(record: Map<String, *>): Boolean =
        !(record[KEY_CIPHERTEXT] as? String).isNullOrBlank() && !(record[KEY_IV] as? String).isNullOrBlank()

    fun load(record: Map<String, *>): String {
        val ciphertextB64 = record[KEY_CIPHERTEXT] as? String ?: return ""
        val ivB64 = record[KEY_IV] as? String ?: return ""
        return try {
            val ciphertext = Base64.getDecoder().decode(ciphertextB64)
            val iv = Base64.getDecoder().decode(ivB64)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getKey(false), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(ciphertext).toString(Charsets.UTF_8)
        } catch (_: Exception) {
            // A temporarily unavailable Keystore must not erase the saved password.
            ""
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "shiepknot_password_aes_v1"
        const val KEY_CIPHERTEXT = "ciphertext"
        const val KEY_IV = "iv"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128

        fun passwordKey(createIfMissing: Boolean): SecretKey {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
            if (existing != null) return existing.secretKey
            if (!createIfMissing) throw KeyStoreException("Password key is unavailable")

            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            generator.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            return generator.generateKey()
        }
    }
}
