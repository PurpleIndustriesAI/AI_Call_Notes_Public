package com.purpleindustries.aicallnotes.media

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WavStreamInspectorTest {
    @Test fun completeAudioIsMeasuredWithoutArrayInspection() {
        val samples = ShortArray(32_000) { if (it < 16_000) 0 else 1000 }
        val pcm = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach(pcm::putShort)
        val wav = WavFile.header(pcm.capacity()) + pcm.array()
        val result = WavStreamInspector.inspect(wav.inputStream())
        assertEquals(2_000, result.durationMs)
        assertEquals(32_000, result.samples)
        assertEquals(0.0, result.clippingRatio, 0.0)
        assertTrue(result.warnings.isEmpty())
    }

    @Test fun onlySilenceOfFifteenSecondsIsReported() {
        fun warnings(silentSeconds: Int): List<String> {
            val pcm = ByteBuffer.allocate((silentSeconds + 5) * 16_000 * 2).order(ByteOrder.LITTLE_ENDIAN)
            repeat((silentSeconds + 5) * 16_000) { pcm.putShort(if (it < silentSeconds * 16_000) 0 else 1000) }
            return WavStreamInspector.inspect((WavFile.header(pcm.capacity()) + pcm.array()).inputStream()).warnings
        }
        assertTrue("long_near_silence" !in warnings(14))
        assertTrue("long_near_silence" in warnings(15))
    }

    @Test fun clippingAndTrailingDataAreRejected() {
        val pcm = ByteBuffer.allocate(32_000).order(ByteOrder.LITTLE_ENDIAN)
        repeat(16_000) { pcm.putShort(Short.MAX_VALUE) }
        val result = WavStreamInspector.inspect((WavFile.header(pcm.capacity()) + pcm.array()).inputStream())
        assertTrue(result.warnings.contains("clipping"))
        var rejected = false
        try {
            WavStreamInspector.inspect((WavFile.header(pcm.capacity()) + pcm.array() + byteArrayOf(1)).inputStream())
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue(rejected)
    }
}
