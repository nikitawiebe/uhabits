package dev.nikitaw.loop.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SyncPreferences(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val tokenCipher = TokenCipher("${appContext.packageName}.sync-token")

    var enabled: Boolean
        get() = preferences.getBoolean(ENABLED_KEY, false)
        set(value) = preferences.edit().putBoolean(ENABLED_KEY, value).apply()

    var hubUrl: String
        get() = preferences.getString(HUB_URL_KEY, "") ?: ""
        set(value) = preferences.edit().putString(HUB_URL_KEY, value.trim()).apply()

    var token: String
        get() = preferences.getString(TOKEN_KEY, null)?.let(tokenCipher::decrypt).orEmpty()
        set(value) {
            val editor = preferences.edit()
            if (value.isBlank()) {
                editor.remove(TOKEN_KEY)
            } else {
                editor.putString(TOKEN_KEY, tokenCipher.encrypt(value))
            }
            editor.apply()
        }

    val deviceId: String
        get() {
            val existing = preferences.getString(DEVICE_ID_KEY, null)
            if (existing != null) return existing
            return UUID.randomUUID().toString().also {
                preferences.edit().putString(DEVICE_ID_KEY, it).commit()
            }
        }

    fun isConfigured(): Boolean = enabled && hubUrl.isNotBlank() && token.isNotBlank()

    private class TokenCipher(private val alias: String) {
        fun encrypt(plainText: String): String {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val ciphertext = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            val payload = ByteBuffer.allocate(Int.SIZE_BYTES + cipher.iv.size + ciphertext.size)
                .putInt(cipher.iv.size)
                .put(cipher.iv)
                .put(ciphertext)
                .array()
            return Base64.encodeToString(payload, Base64.NO_WRAP)
        }

        fun decrypt(encoded: String): String =
            runCatching {
                val payload = ByteBuffer.wrap(Base64.decode(encoded, Base64.NO_WRAP))
                val iv = ByteArray(payload.int).also(payload::get)
                val ciphertext = ByteArray(payload.remaining()).also(payload::get)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
                String(cipher.doFinal(ciphertext), Charsets.UTF_8)
            }.getOrDefault("")

        private fun getOrCreateKey(): SecretKey {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            generator.init(
                KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
            return generator.generateKey()
        }

        companion object {
            private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
            private const val TRANSFORMATION = "AES/GCM/NoPadding"
        }
    }

    companion object {
        const val PREFERENCES_NAME = "loop_n_sync"
        private const val ENABLED_KEY = "enabled"
        private const val HUB_URL_KEY = "hub_url"
        private const val TOKEN_KEY = "encrypted_token"
        private const val DEVICE_ID_KEY = "device_id"
    }
}
