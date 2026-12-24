package com.personalfinance.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class EncryptedBackupCryptoTest {

    @Test
    fun `encrypt and decrypt round-trip preserves exact bytes without exposing plaintext`() {
        val plaintext = """{"transactions":[{"amountMinor":15000000,"desc":"Salario"}]}""".toByteArray(Charsets.UTF_8)
        val pass = "ClaveSegura#2026".toCharArray()

        val encrypted = EncryptedBackupCrypto.encrypt(plaintext, pass, iterations = 10_000)
        val encryptedStr = String(encrypted, Charsets.ISO_8859_1)
        assertFalse(encryptedStr.contains("Salario"))
        assertFalse(encryptedStr.contains("15000000"))

        val decrypted = EncryptedBackupCrypto.decrypt(encrypted, pass)
        assertArrayEquals(plaintext, decrypted)
    }

    @Test
    fun `wrong passphrase fails authentication`() {
        val encrypted = EncryptedBackupCrypto.encrypt("datos-privados".toByteArray(), "ClaveCorrecta1".toCharArray(), iterations = 10_000)
        assertThrows(BackupCryptoException::class.java) {
            EncryptedBackupCrypto.decrypt(encrypted, "ClaveEquivocada".toCharArray())
        }
    }

    @Test
    fun `tampered ciphertext or header fails authentication`() {
        val pass = "ClaveCorrecta1".toCharArray()
        val encrypted = EncryptedBackupCrypto.encrypt("datos-privados".toByteArray(), pass, iterations = 10_000)

        val tamperedBody = encrypted.copyOf()
        tamperedBody[tamperedBody.size - 1] = (tamperedBody[tamperedBody.size - 1].toInt() xor 0xFF).toByte()
        assertThrows(BackupCryptoException::class.java) {
            EncryptedBackupCrypto.decrypt(tamperedBody, pass)
        }

        val tamperedMagic = encrypted.copyOf()
        tamperedMagic[0] = 'X'.code.toByte()
        assertThrows(BackupCryptoException::class.java) {
            EncryptedBackupCrypto.decrypt(tamperedMagic, pass)
        }
    }

    @Test
    fun `short passphrase is rejected`() {
        assertThrows(BackupCryptoException::class.java) {
            EncryptedBackupCrypto.encrypt("hola".toByteArray(), "1234567".toCharArray(), iterations = 10_000)
        }
    }
}
