package com.purpleindustries.aicallnotes.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object ExportVault {
    private val magic = byteArrayOf(65, 67, 78, 1)
    private const val saltBytes = 16
    private const val ivBytes = 12
    private const val iterations = 210_000

    fun encrypt(plaintext: ByteArray, passphrase: CharArray, random: SecureRandom = SecureRandom()): ByteArray {
        validatePassphrase(passphrase)
        val salt = ByteArray(saltBytes).also(random::nextBytes)
        val iv = ByteArray(ivBytes).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, derive(passphrase, salt), GCMParameterSpec(128, iv))
        cipher.updateAAD(magic)
        return magic + salt + iv + cipher.doFinal(plaintext)
    }

    fun decrypt(blob: ByteArray, passphrase: CharArray): ByteArray {
        validatePassphrase(passphrase)
        require(blob.size > magic.size + saltBytes + ivBytes + 16) { "Truncated archive" }
        require(blob.copyOf(magic.size).contentEquals(magic)) { "Unsupported archive version" }
        val saltStart = magic.size
        val ivStart = saltStart + saltBytes
        val bodyStart = ivStart + ivBytes
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            derive(passphrase, blob.copyOfRange(saltStart, ivStart)),
            GCMParameterSpec(128, blob, ivStart, ivBytes),
        )
        cipher.updateAAD(magic)
        return cipher.doFinal(blob, bodyStart, blob.size - bodyStart)
    }

    fun matches(expected: ByteArray, actual: ByteArray): Boolean = MessageDigest.isEqual(expected, actual)

    private fun derive(passphrase: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, iterations, 256)
        return try {
            SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
            passphrase.fill('\u0000')
        }
    }

    private fun validatePassphrase(passphrase: CharArray) {
        require(passphrase.size in 12..1024) { "Recovery passphrase must contain 12 to 1024 characters" }
    }
}
