package com.purpleindustries.aicallnotes.transcription

import com.purpleindustries.aicallnotes.core.ArchiveEnvelope
import com.purpleindustries.aicallnotes.core.CallPolicy
import com.purpleindustries.aicallnotes.core.TranscriptProgress
import com.purpleindustries.aicallnotes.core.TranscriptRevision
import com.purpleindustries.aicallnotes.core.TranscriptSegment
import com.purpleindustries.aicallnotes.media.MediaPcmDecoder
import com.purpleindustries.aicallnotes.media.WavPcmReader
import com.purpleindustries.aicallnotes.storage.ArchiveStore
import java.time.Instant
import kotlinx.coroutines.CancellationException

class TranscriptionCoordinator(
    private val archive: ArchiveStore,
    private val models: ModelManager,
) {
    data class Outcome(val envelope: ArchiveEnvelope, val windows: Int, val state: String)

    /** One recording at a time. A stopped transcript goes on after its last finished part. */
    @Synchronized
    fun transcribe(id: String, language: String, stopped: () -> Boolean = { false }): Outcome {
        val original = requireNotNull(archive.get(id)) { "Recording is no longer available" }
        require(original.native.audioObject != null) { "This record has no audio" }
        require(models.status().ready) { models.status().message }
        val saved = archive.loadProgress(id)?.takeIf { it.language == language }
        val segments = saved?.segments.orEmpty().toMutableList()
        val finished = saved?.windows ?: 0
        var windows = 0
        SherpaTranscriber(models).use { engine ->
            val consume: (FloatArray) -> Unit = { samples ->
                if (windows >= finished) {
                    if (stopped()) throw CancellationException("The transcript goes on later")
                    segments += engine.transcribeWindow(id, windows, samples, language)
                    archive.saveProgress(id, TranscriptProgress(language, windows + 1, segments.toList()))
                }
                windows++
            }
            if (original.native.mediaType.equals("audio/wav", ignoreCase = true) ||
                original.native.mediaType.equals("audio/x-wav", ignoreCase = true)
            ) {
                archive.decryptedAudio(id).use { WavPcmReader.read(it, consume) }
            } else {
                archive.withDecryptedAudio(id) { descriptor, _ -> MediaPcmDecoder.decode(descriptor, consume) }
            }
        }
        val updated = if (segments.isEmpty()) original else archive.update(id) { withTranscript(it, segments) }
        archive.clearProgress(id)
        return Outcome(updated, windows, if (segments.isEmpty()) "no_speech_detected" else "transcribed")
    }

    private fun withTranscript(current: ArchiveEnvelope, segments: List<TranscriptSegment>): ArchiveEnvelope {
        val combined = current.segments.joinToString(" ") { it.text } + " " + segments.joinToString(" ") { it.text }
        val history = if (current.segments.isEmpty()) current.transcriptHistory else current.transcriptHistory + TranscriptRevision(
            revision = current.native.transcriptRevision,
            createdAt = Instant.now().toString(),
            source = current.native.engine ?: "user",
            segments = current.segments,
        )
        return current.copy(
            native = current.native.copy(
                category = CallPolicy.categorize(combined),
                engine = "sherpa-onnx-2.0.4-whisper",
                transcriptRevision = current.native.transcriptRevision + 1,
            ),
            segments = segments.sortedBy { it.startMs },
            transcriptHistory = history,
        )
    }

    fun editTranscript(id: String, editedText: String): ArchiveEnvelope {
        require(editedText.length <= 2_000_000) { "Transcript is too large" }
        val original = requireNotNull(archive.get(id)) { "Recording is no longer available" }
        val history = original.transcriptHistory + TranscriptRevision(
            revision = original.native.transcriptRevision,
            createdAt = Instant.now().toString(),
            source = original.native.engine ?: "user",
            segments = original.segments,
        )
        // A record without a transcript gets its first part here. Otherwise the typed text would be lost.
        val parts = original.segments.ifEmpty { listOf(TranscriptSegment(id, 0, 0, original.native.durationMs ?: 0, "", engine = "user_edit")) }
        val edited = parts.mapIndexed { index, segment ->
            if (index == 0) segment.copy(text = editedText, engine = "user_edit") else segment.copy(text = "")
        }.filter { it.text.isNotBlank() }
        val updated = original.copy(
            native = original.native.copy(
                engine = "user_edit",
                transcriptRevision = original.native.transcriptRevision + 1,
                category = CallPolicy.categorize(editedText),
            ),
            segments = edited,
            transcriptHistory = history,
        )
        archive.save(updated)
        return requireNotNull(archive.get(id))
    }
}
