package com.purpleindustries.aicallnotes.media

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmChunkerTest {
    @Test fun stereoIsDownmixedAndSampleRateIsHalved() {
        val windows = mutableListOf<FloatArray>()
        val sink = PcmChunker(32_000, 2, windows::add)
        val pcm = ByteBuffer.allocate(8_000 * 2 * 2).order(ByteOrder.nativeOrder())
        repeat(8_000) {
            pcm.putShort(1000)
            pcm.putShort(3000)
        }
        pcm.flip()
        sink.acceptPcm16(pcm)
        sink.finish()
        assertEquals(1, windows.size)
        assertEquals(4_000, windows.single().size)
        assertTrue(windows.single().all { it > 0.061f && it < 0.062f })
    }

    @Test fun longInputProducesOnlyBoundedWindows() {
        val windows = mutableListOf<FloatArray>()
        val sink = PcmChunker(16_000, 1, windows::add)
        val seconds = 61
        val pcm = ByteBuffer.allocate(16_000 * seconds * 2).order(ByteOrder.nativeOrder())
        repeat(16_000 * seconds) { pcm.putShort(100) }
        pcm.flip()
        sink.acceptPcm16(pcm)
        sink.finish()
        assertEquals(listOf(480_000, 480_000, 16_000), windows.map { it.size })
    }
}
