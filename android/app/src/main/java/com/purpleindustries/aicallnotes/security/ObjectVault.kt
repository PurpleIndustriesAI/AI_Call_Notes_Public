package com.purpleindustries.aicallnotes.security

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Authenticated, per-object AES-GCM encryption with a fresh random data key. */
class ObjectVault(
    private val secrets: KeyProtector,
    private val random: SecureRandom = SecureRandom(),
) {
    data class Receipt(val plaintextBytes: Long, val sha256: String)

    fun encryptBytes(plaintext: ByteArray, destination: File, aad: String): Receipt =
        encrypt(ByteArrayInputStream(plaintext), destination, aad, plaintext.size.toLong())

    fun encrypt(source: InputStream, destination: File, aad: String, maxPlaintextBytes: Long): Receipt {
        require(maxPlaintextBytes in 0..MAX_OBJECT_BYTES)
        destination.parentFile?.let { require(it.isDirectory || it.mkdirs()) { "Cannot create object directory" } }
        val temporary = File(destination.parentFile, "${destination.name}.${randomSuffix()}.tmp")
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        try {
            FileOutputStream(temporary).use { fileOut ->
                val dataKey = ByteArray(32).also(random::nextBytes)
                val wrappedKey = secrets.encrypt(dataKey)
                require(wrappedKey.size <= 4096) { "Wrapped key is too large" }
                val nonce = ByteArray(12).also(random::nextBytes)
                DataOutputStream(fileOut).apply {
                    write(MAGIC)
                    writeShort(wrappedKey.size)
                    write(wrappedKey)
                    write(nonce)
                    flush()
                }
                val cipher = Cipher.getInstance(TRANSFORMATION)
                try {
                    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(dataKey, "AES"), GCMParameterSpec(128, nonce))
                    cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val allowed = minOf(buffer.size.toLong(), maxPlaintextBytes + 1 - count).toInt()
                        val read = source.read(buffer, 0, allowed)
                        if (read < 0) break
                        if (read == 0) continue
                        count += read
                        if (count > maxPlaintextBytes) throw IOException("Object exceeds the configured size limit")
                        digest.update(buffer, 0, read)
                        val encrypted = cipher.update(buffer, 0, read)
                        if (encrypted != null && encrypted.isNotEmpty()) fileOut.write(encrypted)
                    }
                    val finalBytes = cipher.doFinal()
                    if (finalBytes.isNotEmpty()) fileOut.write(finalBytes)
                } finally {
                    dataKey.fill(0)
                }
                fileOut.fd.sync()
            }
            atomicReplace(temporary, destination)
            return Receipt(count, digest.digest().toHex())
        } catch (error: Throwable) {
            temporary.delete()
            throw error
        }
    }

    fun decryptBytes(source: File, aad: String, maxPlaintextBytes: Long = MAX_METADATA_BYTES): ByteArray {
        val output = BoundedOutputStream(ByteArrayOutputStream(), maxPlaintextBytes)
        decryptTo(source, aad, output, maxPlaintextBytes)
        return (output.wrapped as ByteArrayOutputStream).toByteArray()
    }

    fun decryptTo(source: File, aad: String, output: OutputStream, maxPlaintextBytes: Long = MAX_OBJECT_BYTES): Receipt {
        require(source.isFile) { "Encrypted object is missing" }
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        FileInputStream(source).use { input ->
            val header = readHeader(input)
            val key = secrets.decrypt(header.wrappedKey)
            try {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, header.nonce))
                cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
                val buffer = ByteArray(64 * 1024)
                val plain = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    val produced = cipher.update(buffer, 0, read, plain)
                    if (produced > 0) {
                        count += produced
                        if (count > maxPlaintextBytes) throw IOException("Decrypted object exceeds the size limit")
                        digest.update(plain, 0, produced)
                        output.write(plain, 0, produced)
                    }
                }
                val finalBytes = cipher.doFinal()
                count += finalBytes.size
                if (count > maxPlaintextBytes) throw IOException("Decrypted object exceeds the size limit")
                digest.update(finalBytes)
                output.write(finalBytes)
                output.flush()
            } finally {
                key.fill(0)
            }
        }
        return Receipt(count, digest.digest().toHex())
    }

    /** Closing drains any unread remainder, so every consumer completes the GCM authentication check. */
    fun openDecrypted(source: File, aad: String): InputStream {
        val input = FileInputStream(source)
        try {
            val header = readHeader(input)
            val key = secrets.decrypt(header.wrappedKey)
            try {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, header.nonce))
                cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
                return object : CipherInputStream(input, cipher) {
                    private var closed = false

                    override fun close() {
                        if (closed) return
                        try {
                            val discard = ByteArray(64 * 1024)
                            while (read(discard) >= 0) {
                                // Authentication completes only when CipherInputStream reaches EOF.
                            }
                        } finally {
                            closed = true
                            try {
                                super.close()
                            } finally {
                                key.fill(0)
                            }
                        }
                    }
                }
            } catch (error: Throwable) {
                key.fill(0)
                throw error
            }
        } catch (error: Throwable) {
            input.close()
            throw error
        }
    }

    private fun readHeader(input: InputStream): Header {
        val reader = DataInputStream(input)
        val magic = ByteArray(4)
        reader.readFully(magic)
        require(magic.contentEquals(MAGIC)) { "Unsupported encrypted object" }
        val wrappedSize = reader.readUnsignedShort()
        require(wrappedSize in 32..4096) { "Invalid wrapped key" }
        val wrapped = ByteArray(wrappedSize).also(reader::readFully)
        val nonce = ByteArray(12).also(reader::readFully)
        return Header(wrapped, nonce)
    }

    private data class Header(val wrappedKey: ByteArray, val nonce: ByteArray)

    private class BoundedOutputStream(
        val wrapped: OutputStream,
        private val maximum: Long,
    ) : FilterOutputStream(wrapped) {
        private var count = 0L
        override fun write(value: Int) {
            if (++count > maximum) throw IOException("Object exceeds the configured size limit")
            out.write(value)
        }
        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            count += length
            if (count > maximum) throw IOException("Object exceeds the configured size limit")
            out.write(buffer, offset, length)
        }
    }

    companion object {
        const val MAX_OBJECT_BYTES = 256L * 1024 * 1024
        const val MAX_METADATA_BYTES = 4L * 1024 * 1024
        private val MAGIC = byteArrayOf(65, 67, 78, 50)
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        fun atomicReplace(source: File, destination: File) {
            try {
                Files.move(source.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }

        private fun randomSuffix(): String = ByteArray(8).also(SecureRandom()::nextBytes).toHex()
        private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    }
}
