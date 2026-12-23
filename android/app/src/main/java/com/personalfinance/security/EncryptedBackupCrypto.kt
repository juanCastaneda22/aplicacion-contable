package com.personalfinance.security

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class BackupCryptoException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Pure JDK/Android authenticated encryption envelope for local offline backups.
 *
 * Format (big-endian):
 * - 6 bytes: ASCII magic "PFBK01"
 * - 1 byte:  format version (0x01)
 * - 4 bytes: PBKDF2-HMAC-SHA256 iteration count
 * - 1 byte:  salt length
 * - N bytes: random salt (16 bytes)
 * - 1 byte:  IV length
 * - M bytes: random GCM IV (12 bytes)
 * - rest:    AES-256-GCM ciphertext + 128-bit authentication tag
 *
 * The entire header prefix is bound as GCM Additional Authenticated Data (AAD),
 * so modifying any byte in the header or ciphertext fails authentication.
 */
object EncryptedBackupCrypto {
    private val MAGIC = "PFBK01".toByteArray(Charsets.US_ASCII)
    private const val FORMAT_VERSION: Byte = 1
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    const val DEFAULT_ITERATIONS = 120_000
    const val MIN_PASSPHRASE_LENGTH = 8
    private const val MIN_ITERATIONS = 10_000
    private const val MAX_ITERATIONS = 1_000_000
    private const val MAX_FILE_BYTES = 64 * 1024 * 1024 // 64 MB safety cap

    fun encrypt(
        plaintext: ByteArray,
        passphrase: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
    ): ByteArray {
        if (passphrase.size < MIN_PASSPHRASE_LENGTH) {
            throw BackupCryptoException("La contraseña debe tener al menos $MIN_PASSPHRASE_LENGTH caracteres.")
        }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "Invalid PBKDF2 iterations" }

        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)

        val headerSize = MAGIC.size + 1 + 4 + 1 + salt.size + 1 + iv.size
        val header = ByteBuffer.allocate(headerSize)
            .put(MAGIC)
            .put(FORMAT_VERSION)
            .putInt(iterations)
            .put(salt.size.toByte())
            .put(salt)
            .put(iv.size.toByte())
            .put(iv)
            .array()

        val keyBytes = deriveKey(passphrase, salt, iterations)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(header)
            val ciphertext = cipher.doFinal(plaintext)
            return header + ciphertext
        } finally {
            keyBytes.fill(0)
        }
    }

    fun decrypt(
        envelope: ByteArray,
        passphrase: CharArray,
    ): ByteArray {
        if (passphrase.isEmpty()) {
            throw BackupCryptoException("Ingresa la contraseña del respaldo.")
        }
        if (envelope.size > MAX_FILE_BYTES) {
            throw BackupCryptoException("El archivo de respaldo excede el tamaño permitido.")
        }
        val minHeader = MAGIC.size + 1 + 4 + 1 + 1
        if (envelope.size < minHeader) {
            throw BackupCryptoException("Archivo de respaldo inválido o incompleto.")
        }

        val buffer = ByteBuffer.wrap(envelope)
        val magicBytes = ByteArray(MAGIC.size)
        buffer.get(magicBytes)
        if (!magicBytes.contentEquals(MAGIC)) {
            throw BackupCryptoException("El archivo no es un respaldo válido de Personal Finance.")
        }

        val version = buffer.get()
        if (version != FORMAT_VERSION) {
            throw BackupCryptoException("Versión de respaldo no compatible ($version).")
        }

        val iterations = buffer.int
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            throw BackupCryptoException("Parámetros de cifrado inválidos en el archivo.")
        }

        val saltLen = buffer.get().toInt() and 0xFF
        if (saltLen < 8 || buffer.remaining() < saltLen + 1) {
            throw BackupCryptoException("Archivo de respaldo corrupto (salt inválido).")
        }
        val salt = ByteArray(saltLen)
        buffer.get(salt)

        val ivLen = buffer.get().toInt() and 0xFF
        if (ivLen < 12 || buffer.remaining() < ivLen + (TAG_BITS / 8)) {
            throw BackupCryptoException("Archivo de respaldo corrupto (IV inválido).")
        }
        val iv = ByteArray(ivLen)
        buffer.get(iv)

        val headerEnd = buffer.position()
        val header = envelope.copyOfRange(0, headerEnd)
        val ciphertext = envelope.copyOfRange(headerEnd, envelope.size)

        val keyBytes = deriveKey(passphrase, salt, iterations)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(header)
            return cipher.doFinal(ciphertext)
        } catch (ex: AEADBadTagException) {
            throw BackupCryptoException("Contraseña incorrecta o archivo de respaldo alterado.", ex)
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BITS)
        try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            return factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
