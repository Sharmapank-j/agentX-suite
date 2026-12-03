package com.agentx.core.security

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM + PBKDF2WithHmacSHA256 authenticated encryption codec for `.axbackup` archives.
 *
 * Binary format:
 * - 5 bytes: ASCII magic `"AXBK1"`
 * - 16 bytes: random PBKDF2 salt
 * - 12 bytes: random AES-GCM IV
 * - N bytes: AES-256-GCM ciphertext + 128-bit authentication tag
 */
object EncryptedBackupCodec {
    private val MAGIC = byteArrayOf('A'.code.toByte(), 'X'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte(), '1'.code.toByte())
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val ITERATIONS = 65_536
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128

    fun encrypt(plaintextUtf8: String, passphrase: String): ByteArray {
        require(passphrase.isNotEmpty()) { "Passphrase must not be empty" }
        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { rng.nextBytes(it) }
        val key = deriveKey(passphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintextUtf8.toByteArray(Charsets.UTF_8))

        val out = ByteArray(MAGIC.size + SALT_LEN + IV_LEN + ciphertext.size)
        System.arraycopy(MAGIC, 0, out, 0, MAGIC.size)
        System.arraycopy(salt, 0, out, MAGIC.size, SALT_LEN)
        System.arraycopy(iv, 0, out, MAGIC.size + SALT_LEN, IV_LEN)
        System.arraycopy(ciphertext, 0, out, MAGIC.size + SALT_LEN + IV_LEN, ciphertext.size)
        return out
    }

    fun decrypt(archiveBytes: ByteArray, passphrase: String): String {
        require(passphrase.isNotEmpty()) { "Passphrase must not be empty" }
        val headerSize = MAGIC.size + SALT_LEN + IV_LEN
        require(archiveBytes.size > headerSize) { "Invalid or truncated .axbackup archive" }
        for (i in MAGIC.indices) {
            require(archiveBytes[i] == MAGIC[i]) { "Unrecognized .axbackup header" }
        }
        val salt = archiveBytes.copyOfRange(MAGIC.size, MAGIC.size + SALT_LEN)
        val iv = archiveBytes.copyOfRange(MAGIC.size + SALT_LEN, headerSize)
        val ciphertext = archiveBytes.copyOfRange(headerSize, archiveBytes.size)

        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val plaintext = cipher.doFinal(ciphertext)
        return String(plaintext, Charsets.UTF_8)
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, ITERATIONS, KEY_BITS)
        val secret = factory.generateSecret(spec)
        return SecretKeySpec(secret.encoded, "AES")
    }
}
