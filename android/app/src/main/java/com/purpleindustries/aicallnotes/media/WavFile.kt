package com.purpleindustries.aicallnotes.media

import java.nio.ByteBuffer
import java.nio.ByteOrder

object WavFile {
    data class Inspection(val durationMs: Long, val samples: Long, val warnings: List<String>)

    fun header(dataBytes: Int): ByteArray {
        require(dataBytes >= 0 && dataBytes <= 0x1FFFFFDB)
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()).putInt(36 + dataBytes).put("WAVE".toByteArray())
            put("fmt ".toByteArray()).putInt(16).putShort(1.toShort()).putShort(1.toShort())
            putInt(16_000).putInt(32_000).putShort(2.toShort()).putShort(16.toShort())
            put("data".toByteArray()).putInt(dataBytes)
        }.array()
    }

    fun inspect(bytes: ByteArray): Inspection {
        require(bytes.size >= 44 && bytes.copyOfRange(0, 4).decodeToString() == "RIFF" && bytes.copyOfRange(8, 12).decodeToString() == "WAVE") {
            "Not a RIFF WAVE file"
        }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var position = 12
        var pcm = false
        var dataStart = -1
        var dataLength = -1
        while (position + 8 <= bytes.size) {
            val chunk = bytes.copyOfRange(position, position + 4).decodeToString()
            val length = buffer.getInt(position + 4)
            require(length >= 0 && position + 8L + length <= bytes.size) { "Truncated WAVE chunk" }
            if (chunk == "fmt ") {
                require(length >= 16) { "Missing WAVE format" }
                pcm = buffer.getShort(position + 8).toInt() == 1 &&
                    buffer.getShort(position + 10).toInt() == 1 &&
                    buffer.getInt(position + 12) == 16_000 &&
                    buffer.getShort(position + 22).toInt() == 16
            }
            if (chunk == "data") {
                dataStart = position + 8
                dataLength = length
                break
            }
            position += 8 + length + (length and 1)
        }
        require(pcm && dataStart >= 0 && dataLength % 2 == 0) { "Requires mono 16 kHz 16-bit PCM audio" }
        val sampleCount = dataLength / 2
        require(sampleCount > 0) { "Audio contains no samples" }
        var peak = 0
        var silentSamples = 0
        for (offset in dataStart until dataStart + dataLength step 2) {
            val sample = buffer.getShort(offset).toInt()
            peak = maxOf(peak, kotlin.math.abs(sample))
            if (kotlin.math.abs(sample) < 164) silentSamples++
        }
        val warnings = buildList {
            if (sampleCount < 1_600) add("short_audio")
            if (peak < 164) add("very_low_level")
            if (silentSamples.toDouble() / sampleCount > 0.95) add("mostly_silent")
        }
        return Inspection(sampleCount * 1000L / 16_000, sampleCount.toLong(), warnings)
    }
}
