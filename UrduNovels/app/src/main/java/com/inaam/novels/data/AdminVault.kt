package com.inaam.novels.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

/**
 * Security of the admin panel:
 *  1. The owner's username + password are NOT written anywhere in the app – only a
 *     salted, slow (PBKDF2) hash of them, so they can't be read out of the APK.
 *  2. Wrong tries are counted; after a few the panel locks for a while.
 *  3. The key that is actually able to change the books (GitHub access token) is never
 *     inside the APK. The owner types it once; it is kept encrypted with the phone's
 *     hardware-backed Android Keystore. Without the owner's phone nobody can upload,
 *     change or delete anything – even if they know the password.
 */
class AdminVault(context: Context) {
    private val prefs = context.getSharedPreferences("admin", Context.MODE_PRIVATE)

    // ---- password check -------------------------------------------------

    /** Minutes left while locked, or 0 when a login try is allowed. */
    fun lockedMinutes(): Int {
        val left = prefs.getLong("lock_until", 0L) - System.currentTimeMillis()
        return if (left <= 0) 0 else ((left + 59_999) / 60_000).toInt()
    }

    /** Slow on purpose (call from a background thread). */
    fun checkLogin(username: String, password: String): Boolean {
        if (lockedMinutes() > 0) return false
        val input = (username.trim().lowercase() + ":" + password).toCharArray()
        val spec = PBEKeySpec(input, hex(SALT), ITERATIONS, 256)
        val hash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        val ok = MessageDigest.isEqual(hash, hex(HASH))
        if (ok) {
            prefs.edit().remove("fails").remove("lock_until").apply()
        } else {
            val fails = prefs.getInt("fails", 0) + 1
            val e = prefs.edit().putInt("fails", fails)
            // 5 wrong tries → 5 min, then 10, 20 ... up to 24 hours.
            if (fails >= MAX_TRIES) {
                val minutes = (5L shl (fails - MAX_TRIES).coerceAtMost(9)).coerceAtMost(24 * 60L)
                e.putLong("lock_until", System.currentTimeMillis() + minutes * 60_000L)
            }
            e.apply()
        }
        return ok
    }

    // ---- access token, encrypted with Android Keystore --------------------

    fun hasToken(): Boolean = prefs.contains("key_data")

    fun saveToken(token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val data = cipher.doFinal(token.toByteArray())
        prefs.edit()
            .putString("key_iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("key_data", Base64.encodeToString(data, Base64.NO_WRAP))
            .apply()
    }

    fun loadToken(): String? = runCatching {
        val iv = Base64.decode(prefs.getString("key_iv", null), Base64.NO_WRAP)
        val data = Base64.decode(prefs.getString("key_data", null), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(data))
    }.getOrNull()

    fun clearToken() {
        prefs.edit().remove("key_iv").remove("key_data").apply()
    }

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private companion object {
        const val ALIAS = "admin_panel_key"
        const val MAX_TRIES = 5
        const val ITERATIONS = 150_000
        const val SALT = "c88d04385fc91d31980ec63f2b7c434b"
        const val HASH = "e2312e7e98080328e575b52dd7fd21d75179a9e064baaf0fc8839cfe164d507f"
    }
}
