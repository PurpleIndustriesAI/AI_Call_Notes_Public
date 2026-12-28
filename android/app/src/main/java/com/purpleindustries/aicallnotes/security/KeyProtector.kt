package com.purpleindustries.aicallnotes.security

/** Wraps per-object data keys under either the device key or the user's portable recovery key. */
interface KeyProtector {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(blob: ByteArray): ByteArray
}
