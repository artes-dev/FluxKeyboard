package com.flux.foldakey.sync

import kotlinx.serialization.Serializable
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class DerivedSyncCredentials(
    val workspaceId: String,
    val authToken: String,
    val encryptionKey: ByteArray,
)

@Serializable
data class EncryptedEnvelope(
    val alg: String = "AES-256-GCM",
    val iv: String,
    val ciphertext: String,
)

object SyncCrypto {
    private const val ALPHABET = "23456789abcdefghjkmnpqrstuvwxyz"
    private const val PBKDF2_ITERATIONS = 100_000
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12

    fun generateSyncKey(): String {
        val rng = SecureRandom()
        val groups = List(4) {
            buildString {
                repeat(4) {
                    append(ALPHABET[rng.nextInt(ALPHABET.length)])
                }
            }
        }
        return "flux-${groups.joinToString("-")}"
    }

    fun deriveCredentials(rawSyncKey: String): DerivedSyncCredentials {
        val normalized = rawSyncKey.trim()
        require(normalized.length >= 8) { "Sync Key must be at least 8 characters." }

        val workspaceId = sha256Hex("flux:workspace:$normalized").take(32)
        val authBytes = pbkdf2(normalized, "flux:auth:$workspaceId")
        val encBytes = pbkdf2(normalized, "flux:e2e:$workspaceId")

        val authToken = Base64.getUrlEncoder().withoutPadding().encodeToString(authBytes)
        return DerivedSyncCredentials(
            workspaceId = workspaceId,
            authToken = authToken,
            encryptionKey = encBytes,
        )
    }

    fun encrypt(plaintext: String, keyBytes: ByteArray): EncryptedEnvelope {
        val iv = ByteArray(GCM_IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val enc = Base64.getUrlEncoder().withoutPadding()
        return EncryptedEnvelope(
            alg = "AES-256-GCM",
            iv = enc.encodeToString(iv),
            ciphertext = enc.encodeToString(encrypted),
        )
    }

    fun decrypt(envelope: EncryptedEnvelope, keyBytes: ByteArray): String {
        val dec = Base64.getUrlDecoder()
        val iv = dec.decode(envelope.iv)
        val ciphertext = dec.decode(envelope.ciphertext)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        val plain = cipher.doFinal(ciphertext)
        return String(plain, Charsets.UTF_8)
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun pbkdf2(passphrase: String, salt: String): ByteArray {
        val spec = PBEKeySpec(
            passphrase.toCharArray(),
            salt.toByteArray(Charsets.UTF_8),
            PBKDF2_ITERATIONS,
            KEY_BITS,
        )
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }
}
