package com.purpleindustries.aicallnotes.security

import javax.crypto.AEADBadTagException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportVaultTest {
    @Test fun encryptedArchiveRoundTripsAndRejectsWrongKey() {
        val original = "private synthetic transcript".toByteArray()
        val encrypted = ExportVault.encrypt(original, "correct horse battery".toCharArray())
        assertFalse(String(encrypted).contains("private synthetic"))
        val decrypted = ExportVault.decrypt(encrypted, "correct horse battery".toCharArray())
        assertArrayEquals(original, decrypted)
        var rejected = false
        try {
            ExportVault.decrypt(encrypted, "wrong recovery key".toCharArray())
        } catch (_: AEADBadTagException) {
            rejected = true
        }
        assertTrue(rejected)
    }

    @Test(expected = IllegalArgumentException::class)
    fun shortPassphraseIsRejected() {
        ExportVault.encrypt(byteArrayOf(1), "short".toCharArray())
    }
}
