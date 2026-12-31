package com.contextdev.bloodbrowser.data

import android.util.Base64
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-end encrypted backup/sync bundle (AES-256-GCM + PBKDF2WithHmacSHA256).
 * Users can export/share an encrypted `.csync` payload or paste/import it on another device
 * with the same passphrase. No server sees plaintext bookmarks, settings, or extensions.
 */
object EncryptedSync {
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    fun encrypt(plaintext: String, passphrase: String): String {
        require(passphrase.length >= 6) { "Passphrase must be at least 6 characters" }
        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return JSONObject().apply {
            put("v", 1)
            put("alg", "AES-256-GCM")
            put("salt", java.util.Base64.getEncoder().encodeToString(salt))
            put("iv", java.util.Base64.getEncoder().encodeToString(iv))
            put("ct", java.util.Base64.getEncoder().encodeToString(ct))
        }.toString()
    }

    fun decrypt(bundleJson: String, passphrase: String): String {
        val obj = JSONObject(bundleJson)
        require(obj.optInt("v", 0) == 1) { "Unsupported sync bundle version" }
        val salt = java.util.Base64.getDecoder().decode(obj.getString("salt"))
        val iv = java.util.Base64.getDecoder().decode(obj.getString("iv"))
        val ct = java.util.Base64.getDecoder().decode(obj.getString("ct"))
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val pt = cipher.doFinal(ct)
        return String(pt, Charsets.UTF_8)
    }

    fun buildPayload(bookmarksJson: String, siteSettingsJson: String): String =
        JSONObject().apply {
            put("exported_at", System.currentTimeMillis())
            put("bookmarks", org.json.JSONArray(bookmarksJson))
            put("site_settings", JSONObject(siteSettingsJson.ifBlank { "{}" }))
        }.toString()
}
