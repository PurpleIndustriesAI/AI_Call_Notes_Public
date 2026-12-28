package com.purpleindustries.aicallnotes.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecretVault : KeyProtector {
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val body = cipher.doFinal(plaintext)
        return byteArrayOf(VERSION, cipher.iv.size.toByte()) + cipher.iv + body
    }

    override fun decrypt(blob: ByteArray): ByteArray {
        require(blob.size > 29 && blob[0] == VERSION) { "Unsupported or truncated encrypted object" }
        val ivLength = blob[1].toInt()
        require(ivLength == 12 && blob.size > 2 + ivLength + 16) { "Invalid encrypted object" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob, 2, ivLength))
        return cipher.doFinal(blob, 2 + ivLength, blob.size - 2 - ivLength)
    }

    private companion object {
        const val KEY_ALIAS = "ai-call-notes-local-v1"
        const val VERSION: Byte = 1
    }
}
