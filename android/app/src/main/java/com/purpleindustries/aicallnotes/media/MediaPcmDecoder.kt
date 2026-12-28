package com.purpleindustries.aicallnotes.media

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import java.io.FileDescriptor
import java.io.IOException

/** Full MediaCodec decode to transient PCM windows; the encrypted original remains unchanged. */
object MediaPcmDecoder {
    fun decode(descriptor: FileDescriptor, onWindow: (FloatArray) -> Unit) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(descriptor)
            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IOException("No supported audio track")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val duration = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else -1
            require(duration < 0 || duration <= MAX_DURATION_US) { "Audio exceeds the two-hour decode limit" }
            val mime = requireNotNull(format.getString(MediaFormat.KEY_MIME))
            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }
            val info = MediaCodec.BufferInfo()
            var chunker: PcmChunker? = null
            var inputEnded = false
            var outputEnded = false
            var lastProgress = SystemClock.elapsedRealtime()
            while (!outputEnded) {
                if (!inputEnded) {
                    val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val input = requireNotNull(codec.getInputBuffer(inputIndex))
                        val size = extractor.readSampleData(input, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEnded = true
                        } else {
                            codec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                        lastProgress = SystemClock.elapsedRealtime()
                    }
                }
                val outputIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val changed = codec.outputFormat
                        val rate = changed.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        val channels = changed.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        chunker?.finish()
                        chunker = PcmChunker(rate, channels, onWindow)
                        lastProgress = SystemClock.elapsedRealtime()
                    }
                    outputIndex >= 0 -> {
                        if (info.size > 0) {
                            val output = requireNotNull(codec.getOutputBuffer(outputIndex)).duplicate()
                            output.position(info.offset)
                            output.limit(info.offset + info.size)
                            val sink = chunker ?: run {
                                val rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                val channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                PcmChunker(rate, channels, onWindow).also { chunker = it }
                            }
                            val encoding = if (codec.outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                codec.outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            } else android.media.AudioFormat.ENCODING_PCM_16BIT
                            when (encoding) {
                                android.media.AudioFormat.ENCODING_PCM_16BIT -> sink.acceptPcm16(output)
                                android.media.AudioFormat.ENCODING_PCM_FLOAT -> sink.acceptFloat(output)
                                else -> throw IOException("Unsupported decoded PCM encoding")
                            }
                        }
                        codec.releaseOutputBuffer(outputIndex, false)
                        outputEnded = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        lastProgress = SystemClock.elapsedRealtime()
                    }
                }
                if (SystemClock.elapsedRealtime() - lastProgress > 30_000) throw IOException("Audio decoder stopped making progress")
            }
            requireNotNull(chunker) { "Decoder produced no PCM format" }.finish()
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            codec?.release()
            extractor.release()
        }
    }

    private const val TIMEOUT_US = 10_000L
    private const val MAX_DURATION_US = 2L * 60 * 60 * 1_000_000
}
