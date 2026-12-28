package com.purpleindustries.aicallnotes.transcription

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.purpleindustries.aicallnotes.core.TranscriptSegment
import java.io.Closeable

/** Real local Whisper inference over bounded PCM windows. No network or text-model substitution. */
class SherpaTranscriber(
    private val models: ModelManager,
    private val threads: Int = 2,
) : Closeable {
    private var recognizer: OfflineRecognizer? = null
    private var loadedLanguage: String? = null

    @Synchronized
    fun transcribeWindow(
        callId: String,
        windowIndex: Int,
        samples: FloatArray,
        language: String,
    ): List<TranscriptSegment> {
        require(samples.isNotEmpty() && samples.size <= WINDOW_SAMPLES) { "Invalid transcription window" }
        require(language in SUPPORTED_LANGUAGES) { "Unsupported manual language selection" }
        val engine = recognizer(language)
        val stream = engine.createStream()
        try {
            stream.acceptWaveform(samples, SAMPLE_RATE)
            engine.decode(stream)
            val result = engine.getResult(stream)
            val text = result.text.trim()
            if (text.isEmpty()) return emptyList()
            val start = windowIndex.toLong() * WINDOW_MS
            val end = start + samples.size * 1000L / SAMPLE_RATE
            return listOf(
                TranscriptSegment(
                    callId = callId,
                    index = windowIndex,
                    startMs = start,
                    endMs = end,
                    text = text,
                    speaker = "unknown",
                    engine = "sherpa-onnx-2.0.4-whisper",
                    confidence = null,
                ),
            )
        } finally {
            stream.release()
        }
    }

    private fun recognizer(language: String): OfflineRecognizer {
        recognizer?.let { if (loadedLanguage == language) return it else it.release() }
        recognizer = null
        loadedLanguage = null
        val status = models.status()
        check(status.ready) { status.message }
        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
            modelConfig = OfflineModelConfig(
                whisper = OfflineWhisperModelConfig(
                    encoder = models.file(ModelManager.ModelFile.ENCODER).absolutePath,
                    decoder = models.file(ModelManager.ModelFile.DECODER).absolutePath,
                    language = language,
                    task = "transcribe",
                    enableTokenTimestamps = true,
                ),
                tokens = models.file(ModelManager.ModelFile.TOKENS).absolutePath,
                modelType = "whisper",
                numThreads = threads,
                debug = false,
                provider = "cpu",
            ),
            decodingMethod = "greedy_search",
        )
        return OfflineRecognizer(config = config).also {
            recognizer = it
            loadedLanguage = language
        }
    }

    @Synchronized
    override fun close() {
        recognizer?.release()
        recognizer = null
        loadedLanguage = null
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val WINDOW_SECONDS = 30
        const val WINDOW_SAMPLES = SAMPLE_RATE * WINDOW_SECONDS
        const val WINDOW_MS = WINDOW_SECONDS * 1000L
        val SUPPORTED_LANGUAGES = setOf("en", "zh", "ja", "yue")
    }
}
