package com.dxmirby.doorwatch.presentation

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import androidx.core.content.edit

class SecureStore(context: Context) {
    private val prefs = context.getSharedPreferences("door_secure_store", Context.MODE_PRIVATE)
    private val keyAlias = "door_watch_key"
    private val keyStoreName = "AndroidKeyStore"
    private val transformation = "AES/GCM/NoPadding"

    init {
        ensureKey()
    }

    fun putString(key: String, value: String) {
        prefs.edit {
            putString(key, encrypt(value))
        }
    }

    fun getString(key: String): String {
        val encrypted = prefs.getString(key, null) ?: return ""
        return decrypt(encrypted)
    }

    fun clear() {
        prefs.edit { clear() }
    }

    private fun ensureKey() {
        val keyStore = KeyStore.getInstance(keyStoreName)
        keyStore.load(null)

        if (keyStore.containsAlias(keyAlias)) return

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            keyStoreName
        )

        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()

        keyGenerator.init(spec)
        keyGenerator.generateKey()
    }

    private fun getSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(keyStoreName)
        keyStore.load(null)
        return keyStore.getKey(keyAlias, null) as SecretKey
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(transformation)
        cipher.init(Cipher.ENCRYPT_MODE, getSecretKey())

        val iv = cipher.iv
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))

        val ivText = Base64.encodeToString(iv, Base64.NO_WRAP)
        val encryptedText = Base64.encodeToString(encrypted, Base64.NO_WRAP)

        return "$ivText.$encryptedText"
    }

    private fun decrypt(value: String): String {
        return try {
            val parts = value.split(".")

            if (parts.size != 2) {
                return ""
            }

            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)

            val cipher = Cipher.getInstance(transformation)
            cipher.init(Cipher.DECRYPT_MODE, getSecretKey(), GCMParameterSpec(128, iv))

            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (e: Exception) {
            ""
        }
    }
}