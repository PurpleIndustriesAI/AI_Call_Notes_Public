package com.purpleindustries.aicallnotes.media

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WavFileTest {
    @Test fun fullPcmAudioIsDecodedAndMeasured() {
        val samples = ShortArray(16_000) { if (it % 2 == 0) 1000 else -1000 }
        val pcm = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach(pcm::putShort)
        val bytes = WavFile.header(pcm.capacity()) + pcm.array()
        val result = WavFile.inspect(bytes)
        assertEquals(1000, result.durationMs)
        assertEquals(16_000, result.samples)
        assertTrue(result.warnings.isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun truncatedAudioFails() {
        WavFile.inspect(WavFile.header(100) + ByteArray(20))
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyAudioFails() {
        WavFile.inspect(WavFile.header(0))
    }
}
