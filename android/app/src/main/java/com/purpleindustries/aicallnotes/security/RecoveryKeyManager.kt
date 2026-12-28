package com.purpleindustries.aicallnotes.security

import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class RecoveryKeyManager(context: Context) {
    private val appContext = context.applicationContext
    private val keyFile = File(context.noBackupFilesDir, "recovery/portable-key.acn")
    private val deviceVault = ObjectVault(SecretVault())

    @Synchronized
    fun getOrCreate(): ByteArray {
        if (keyFile.isFile) {
            return deviceVault.decryptBytes(keyFile, AAD, 32).also { require(it.size == 32) { "Invalid recovery key" } }
        }
        val key = ByteArray(32).also(SecureRandom()::nextBytes)
        deviceVault.encryptBytes(key, keyFile, AAD)
        return key.copyOf()
    }

    fun protector(): KeyProtector = RecoveryKeyProtector(getOrCreate())

    fun export(destination: Uri, passphrase: CharArray) {
        val key = getOrCreate()
        try {
            val encrypted = ExportVault.encrypt(key, passphrase)
            appContext.contentResolver.openOutputStream(destination, "wt")?.use { it.write(encrypted) }
                ?: throw IllegalArgumentException("Unable to open recovery-key destination")
        } finally {
            key.fill(0)
        }
    }

    @Synchronized
    fun import(source: Uri, passphrase: CharArray) {
        val bytes = appContext.contentResolver.openInputStream(source)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(1024)
            var total = 0
            while (true) {
                val read = input.read(buffer, 0, minOf(buffer.size, 4097 - total))
                if (read < 0) break
                total += read
                require(total <= 4096) { "Recovery-key file is too large" }
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        } ?: throw IllegalArgumentException("Unable to open recovery-key file")
        val key = ExportVault.decrypt(bytes, passphrase)
        try {
            require(key.size == 32) { "Recovery key has an invalid length" }
            deviceVault.encryptBytes(key, keyFile, AAD)
        } finally {
            key.fill(0)
        }
    }

    private class RecoveryKeyProtector(private val key: ByteArray) : KeyProtector {
        override fun encrypt(plaintext: ByteArray): ByteArray {
            val nonce = ByteArray(12).also(SecureRandom()::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            return byteArrayOf(1, 12) + nonce + cipher.doFinal(plaintext)
        }

        override fun decrypt(blob: ByteArray): ByteArray {
            require(blob.size > 30 && blob[0] == 1.toByte() && blob[1] == 12.toByte()) { "Invalid wrapped data key" }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, blob, 2, 12))
            return cipher.doFinal(blob, 14, blob.size - 14)
        }
    }

    private companion object {
        const val AAD = "ai-call-notes/recovery-key/v1"
    }
}
