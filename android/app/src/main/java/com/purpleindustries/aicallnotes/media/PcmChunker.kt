package com.purpleindustries.aicallnotes.media

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Deterministic downmix and nearest-sample conversion to bounded 30-second 16 kHz windows. */
class PcmChunker(
    private val sampleRate: Int,
    private val channels: Int,
    private val onWindow: (FloatArray) -> Unit,
) {
    private val window = FloatArray(WINDOW_SAMPLES)
    private var windowSize = 0
    private var inputFrames = 0L
    private var outputFrames = 0L

    init {
        require(sampleRate in 8_000..192_000 && channels in 1..8) { "Unsupported PCM format" }
    }

    fun acceptPcm16(bytes: ByteBuffer) {
        val input = bytes.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
        val frame = ShortArray(channels)
        while (input.remaining() >= channels) {
            input.get(frame)
            var sum = 0.0
            frame.forEach { sum += it / 32768.0 }
            acceptFrame((sum / channels).toFloat())
        }
        require(!input.hasRemaining()) { "Partial PCM frame" }
    }

    fun acceptFloat(bytes: ByteBuffer) {
        val input = bytes.duplicate().order(ByteOrder.nativeOrder()).asFloatBuffer()
        val frame = FloatArray(channels)
        while (input.remaining() >= channels) {
            input.get(frame)
            var sum = 0.0
            frame.forEach { sum += it.coerceIn(-1f, 1f) }
            acceptFrame((sum / channels).toFloat())
        }
        require(!input.hasRemaining()) { "Partial float PCM frame" }
    }

    fun finish() {
        if (windowSize > 0) {
            onWindow(window.copyOf(windowSize))
            windowSize = 0
        }
    }

    private fun acceptFrame(sample: Float) {
        while (outputFrames * sampleRate <= inputFrames * TARGET_RATE) {
            window[windowSize++] = sample
            outputFrames++
            if (windowSize == WINDOW_SAMPLES) {
                onWindow(window.copyOf())
                windowSize = 0
            }
        }
        inputFrames++
        require(inputFrames <= sampleRate.toLong() * MAX_SECONDS) { "Decoded audio exceeds the two-hour limit" }
    }

    companion object {
        const val TARGET_RATE = 16_000
        const val WINDOW_SAMPLES = TARGET_RATE * 30
        private const val MAX_SECONDS = 2 * 60 * 60
    }
}
