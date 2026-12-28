package com.purpleindustries.aicallnotes.media

import java.io.EOFException
import java.io.InputStream
import kotlin.math.abs

/** Full streaming validation for mono 16 kHz PCM without loading customer audio into memory. */
object WavStreamInspector {
    private const val LONG_SILENCE_MS = 15_000L

    data class Inspection(
        val durationMs: Long,
        val samples: Long,
        val warnings: List<String>,
        val peak: Int,
        val clippingRatio: Double,
        val longestSilenceMs: Long,
    )

    fun inspect(input: InputStream): Inspection {
        require(input.ascii(4) == "RIFF") { "Not a RIFF file" }
        val riffBytes = input.u32()
        require(riffBytes >= 36 && riffBytes <= 0xFFFFFFFFL) { "Invalid RIFF length" }
        require(input.ascii(4) == "WAVE") { "Not a WAVE file" }
        var remaining = riffBytes - 4
        var pcm = false
        var measured: Measured? = null
        while (remaining > 0) {
            require(remaining >= 8) { "Truncated WAVE chunk header" }
            val chunk = input.ascii(4)
            val length = input.u32()
            remaining -= 8
            require(length <= remaining && length <= Int.MAX_VALUE) { "Truncated or oversized WAVE chunk" }
            when (chunk) {
                "fmt " -> {
                    require(length >= 16 && measured == null) { "Invalid WAVE format chunk" }
                    val format = input.u16()
                    val channels = input.u16()
                    val sampleRate = input.u32()
                    input.skipFully(6)
                    val bits = input.u16()
                    input.skipFully(length - 16)
                    pcm = format == 1 && channels == 1 && sampleRate == 16_000L && bits == 16
                }
                "data" -> {
                    require(pcm && measured == null && length > 0 && length % 2 == 0L) {
                        "Requires nonempty mono 16 kHz 16-bit PCM audio"
                    }
                    measured = measure(input, length)
                }
                else -> input.skipFully(length)
            }
            remaining -= length
            if (length % 2 == 1L && remaining > 0) {
                input.skipFully(1)
                remaining--
            }
        }
        require(input.read() == -1) { "Unexpected data after RIFF container" }
        val result = requireNotNull(measured) { "Missing WAVE audio data" }
        val warnings = buildList {
            if (result.samples < 1_600) add("short_audio")
            if (result.peak < 104) add("very_low_level")
            if (result.silentSamples.toDouble() / result.samples > 0.95) add("mostly_silent")
            if (result.longestSilence * 1000 / 16_000 >= LONG_SILENCE_MS) add("long_near_silence")
            if (result.clipped.toDouble() / result.samples > 0.01) add("clipping")
        }
        return Inspection(
            durationMs = result.samples * 1000 / 16_000,
            samples = result.samples,
            warnings = warnings,
            peak = result.peak,
            clippingRatio = result.clipped.toDouble() / result.samples,
            longestSilenceMs = result.longestSilence * 1000 / 16_000,
        )
    }

    private fun measure(input: InputStream, bytes: Long): Measured {
        var remaining = bytes
        val buffer = ByteArray(64 * 1024)
        var samples = 0L
        var silent = 0L
        var clipped = 0L
        var peak = 0
        var silenceRun = 0L
        var longestSilence = 0L
        while (remaining > 0) {
            val wanted = minOf(buffer.size.toLong(), remaining).toInt() and 0x7FFFFFFE
            input.readFully(buffer, wanted)
            var offset = 0
            while (offset < wanted) {
                val sample = (buffer[offset].toInt() and 0xff) or (buffer[offset + 1].toInt() shl 8)
                val magnitude = abs(sample)
                peak = maxOf(peak, magnitude)
                if (magnitude < 104) {
                    silent++
                    silenceRun++
                    longestSilence = maxOf(longestSilence, silenceRun)
                } else {
                    silenceRun = 0
                }
                if (magnitude >= 32_703) clipped++
                samples++
                offset += 2
            }
            remaining -= wanted
        }
        return Measured(samples, silent, clipped, peak, longestSilence)
    }

    private data class Measured(
        val samples: Long,
        val silentSamples: Long,
        val clipped: Long,
        val peak: Int,
        val longestSilence: Long,
    )

    private fun InputStream.ascii(length: Int): String {
        val bytes = ByteArray(length)
        readFully(bytes, length)
        return bytes.decodeToString()
    }

    private fun InputStream.u16(): Int {
        val bytes = ByteArray(2)
        readFully(bytes, 2)
        return (bytes[0].toInt() and 0xff) or ((bytes[1].toInt() and 0xff) shl 8)
    }

    private fun InputStream.u32(): Long {
        val bytes = ByteArray(4)
        readFully(bytes, 4)
        return (bytes[0].toLong() and 0xff) or
            ((bytes[1].toLong() and 0xff) shl 8) or
            ((bytes[2].toLong() and 0xff) shl 16) or
            ((bytes[3].toLong() and 0xff) shl 24)
    }

    private fun InputStream.readFully(target: ByteArray, length: Int) {
        var offset = 0
        while (offset < length) {
            val read = read(target, offset, length - offset)
            if (read < 0) throw EOFException("Truncated WAVE data")
            if (read > 0) offset += read
        }
    }

    private fun InputStream.skipFully(length: Long) {
        var remaining = length
        val buffer = ByteArray(8192)
        while (remaining > 0) {
            val read = read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read < 0) throw EOFException("Truncated WAVE chunk")
            if (read > 0) remaining -= read
        }
    }
}
