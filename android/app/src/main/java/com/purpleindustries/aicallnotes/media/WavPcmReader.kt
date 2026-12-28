package com.purpleindustries.aicallnotes.media

import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Streams validated mono PCM directly into transcription windows without a plaintext copy. */
object WavPcmReader {
    fun read(input: InputStream, onWindow: (FloatArray) -> Unit) {
        require(input.text(4) == "RIFF" && input.long() >= 36) { "Invalid RIFF WAVE header" }
        require(input.text(4) == "WAVE") { "Invalid WAVE identifier" }
        var pcm = false
        var readAudio = false
        var chunker: PcmChunker? = null
        while (true) {
            val name = input.read(4) ?: break
            val length = input.long()
            require(length <= Int.MAX_VALUE) { "Oversized WAVE chunk" }
            when (name) {
                "fmt " -> {
                    require(length >= 16 && !readAudio) { "Invalid format chunk" }
                    val format = input.short()
                    val channels = input.short()
                    val rate = input.long()
                    input.discard(6)
                    val bits = input.short()
                    input.discard(length - 16)
                    pcm = format == 1 && channels == 1 && rate == 16_000L && bits == 16
                }
                "data" -> {
                    require(pcm && !readAudio && length > 0 && length % 2 == 0L) { "Unsupported or empty PCM audio" }
                    val sink = PcmChunker(16_000, 1, onWindow).also { chunker = it }
                    var remaining = length
                    val buffer = ByteArray(64 * 1024)
                    while (remaining > 0) {
                        val size = minOf(remaining, buffer.size.toLong()).toInt()
                        input.exact(buffer, size)
                        sink.acceptPcm16(ByteBuffer.wrap(buffer, 0, size).order(ByteOrder.LITTLE_ENDIAN))
                        remaining -= size
                    }
                    readAudio = true
                }
                else -> input.discard(length)
            }
            if (length % 2 == 1L) input.discard(1)
        }
        require(readAudio) { "Missing WAVE audio" }
        chunker?.finish()
    }

    private fun InputStream.text(length: Int): String {
        val bytes = ByteArray(length)
        exact(bytes, length)
        return bytes.decodeToString()
    }

    private fun InputStream.short(): Int {
        val bytes = ByteArray(2)
        exact(bytes, 2)
        return (bytes[0].toInt() and 255) or ((bytes[1].toInt() and 255) shl 8)
    }

    private fun InputStream.long(): Long {
        val bytes = ByteArray(4)
        exact(bytes, 4)
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xffffffffL
    }

    private fun InputStream.read(length: Int): String? {
        val bytes = ByteArray(length)
        val first = read()
        if (first < 0) return null
        bytes[0] = first.toByte()
        exact(bytes, length, 1)
        return bytes.decodeToString()
    }

    private fun InputStream.exact(target: ByteArray, length: Int, initial: Int = 0) {
        var offset = initial
        while (offset < length) {
            val count = read(target, offset, length - offset)
            if (count < 0) throw EOFException("Truncated WAVE audio")
            if (count > 0) offset += count
        }
    }

    private fun InputStream.discard(length: Long) {
        var remaining = length
        val buffer = ByteArray(8192)
        while (remaining > 0) {
            val count = read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
            if (count < 0) throw EOFException("Truncated WAVE chunk")
            if (count > 0) remaining -= count
        }
    }
}
