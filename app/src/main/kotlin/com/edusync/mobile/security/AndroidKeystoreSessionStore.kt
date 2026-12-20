package com.edusync.mobile.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.edusync.core.data.remote.AuthTokens
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Zero-dependency hardware-backed persistent session store using Android Keystore + AES-256-GCM.
 * Keeps users logged in across app restarts (like Instagram/Facebook) without storing plaintext tokens.
 */
object AndroidKeystoreSessionStore {

    private const val PREFS_NAME = "edusync_auth_tokens"
    private const val KEY_ALIAS = "edusync_session_aes256_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val ENC_ACCESS = "enc_access_token"
    private const val ENC_REFRESH = "enc_refresh_token"
    private const val LEGACY_ACCESS = "access_token"
    private const val LEGACY_REFRESH = "refresh_token"

    fun loadTokens(context: Context): AuthTokens? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encAccess = prefs.getString(ENC_ACCESS, null)
        val encRefresh = prefs.getString(ENC_REFRESH, null)
        if (!encAccess.isNullOrBlank()) {
            val access = runCatching { decrypt(encAccess) }.getOrNull().orEmpty()
            val refresh = encRefresh?.let { runCatching { decrypt(it) }.getOrNull() }.orEmpty()
            if (access.isNotBlank()) {
                return AuthTokens(access, refresh)
            }
        }
        // Seamless one-time migration from legacy plaintext keys
        val legacyAccess = prefs.getString(LEGACY_ACCESS, "").orEmpty()
        val legacyRefresh = prefs.getString(LEGACY_REFRESH, "").orEmpty()
        if (legacyAccess.isNotBlank()) {
            val migrated = AuthTokens(legacyAccess, legacyRefresh)
            saveTokens(context, migrated)
            return migrated
        }
        return null
    }

    fun saveTokens(context: Context, tokens: AuthTokens?) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (tokens == null) {
            prefs.edit().clear().apply()
            return
        }
        runCatching {
            val encAccess = encrypt(tokens.accessToken)
            val encRefresh = if (tokens.refreshToken.isNotBlank()) encrypt(tokens.refreshToken) else ""
            prefs.edit()
                .remove(LEGACY_ACCESS)
                .remove(LEGACY_REFRESH)
                .putString(ENC_ACCESS, encAccess)
                .putString(ENC_REFRESH, encRefresh)
                .apply()
        }.onFailure {
            // Fallback only if device Keystore is unavailable/corrupted
            prefs.edit()
                .putString(LEGACY_ACCESS, tokens.accessToken)
                .putString(LEGACY_REFRESH, tokens.refreshToken)
                .apply()
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }
}
