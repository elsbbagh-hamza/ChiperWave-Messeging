package com.example.security

import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedPayload(
    val cipherTextBase64: String,
    val ivBase64: String,
    val keyChecksum: String
)

object CryptoEngine {
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    private const val PBKDF2_ALGO = "PBKDF2WithHmacSHA256"
    private const val PBKDF2_ITERATIONS = 65_536
    private const val PBKDF2_KEY_BITS = 256

    private val secureRandom = SecureRandom()

    fun normalizePhone(raw: String): String {
        val trimmed = raw.trim()
        val hasPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() }
        return if (hasPlus) "+$digits" else if (digits.length == 10) "+1$digits" else "+$digits"
    }

    fun maskPhone(normalized: String): String {
        val tail = normalized.takeLast(4)
        return "••• $tail"
    }

    fun hashPhone(normalizedPhone: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalizedPhone.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun generateSaltBase64(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    fun hashPassword(password: String, saltBase64: String): String {
        val saltBytes = Base64.decode(saltBase64, Base64.NO_WRAP)
        val spec = PBEKeySpec(password.toCharArray(), saltBytes, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS)
        val factory = SecretKeyFactory.getInstance(PBKDF2_ALGO)
        val encoded = factory.generateSecret(spec).encoded
        return Base64.encodeToString(encoded, Base64.NO_WRAP)
    }

    fun verifyPassword(password: String, saltBase64: String, expectedHashBase64: String): Boolean {
        return try {
            val actual = Base64.decode(hashPassword(password, saltBase64), Base64.NO_WRAP)
            val expected = Base64.decode(expectedHashBase64, Base64.NO_WRAP)
            MessageDigest.isEqual(actual, expected)
        } catch (_: Exception) {
            false
        }
    }

    fun deriveIdentityKeyMaterial(uid: String, phoneNormalized: String, password: String): Pair<String, String> {
        val seed = "CW-E2EE-ID:$uid:$phoneNormalized:$password"
        val hash = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(StandardCharsets.UTF_8))
        val publicKeyBase64 = Base64.encodeToString(hash, Base64.NO_WRAP)
        val hex = hash.joinToString("") { "%02X".format(it) }
        val fingerprint = "${hex.substring(0, 4)}-${hex.substring(4, 8)}-${hex.substring(8, 12)}"
        return publicKeyBase64 to fingerprint
    }

    fun deriveConversationKey(conversationId: String, participantUids: List<String>): SecretKeySpec {
        val sorted = participantUids.sorted().joinToString(":")
        val material = "CipherWave-AES256-GCM|$conversationId|$sorted"
        val keyBytes = MessageDigest.getInstance("SHA-256")
            .digest(material.toByteArray(StandardCharsets.UTF_8))
        return SecretKeySpec(keyBytes, "AES")
    }

    fun keyChecksum(key: SecretKeySpec): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.encoded)
        return digest.take(4).joinToString("") { "%02X".format(it) }
    }

    fun encryptText(
        plaintext: String,
        conversationId: String,
        participantUids: List<String>
    ): EncryptedPayload {
        val key = deriveConversationKey(conversationId, participantUids)
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        return EncryptedPayload(
            cipherTextBase64 = Base64.encodeToString(encrypted, Base64.NO_WRAP),
            ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP),
            keyChecksum = keyChecksum(key)
        )
    }

    fun decryptText(
        cipherTextBase64: String,
        ivBase64: String,
        conversationId: String,
        participantUids: List<String>
    ): String {
        return try {
            val key = deriveConversationKey(conversationId, participantUids)
            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            val cipherBytes = Base64.decode(cipherTextBase64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            "[Encrypted payload — key verification pending]"
        }
    }

    fun encryptBytes(
        rawBytes: ByteArray,
        conversationId: String,
        participantUids: List<String>,
        ivBase64: String
    ): String {
        val key = deriveConversationKey(conversationId, participantUids)
        val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(rawBytes)
        return Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    fun decryptBytes(
        encryptedBase64: String,
        ivBase64: String,
        conversationId: String,
        participantUids: List<String>
    ): ByteArray? {
        return try {
            val key = deriveConversationKey(conversationId, participantUids)
            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            val cipherBytes = Base64.decode(encryptedBase64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(cipherBytes)
        } catch (_: Exception) {
            null
        }
    }
}
