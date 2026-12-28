package com.purpleindustries.aicallnotes.transcription

import com.purpleindustries.aicallnotes.core.ArchiveEnvelope
import com.purpleindustries.aicallnotes.core.CallPolicy
import com.purpleindustries.aicallnotes.core.TranscriptRevision
import com.purpleindustries.aicallnotes.media.MediaPcmDecoder
import com.purpleindustries.aicallnotes.media.WavPcmReader
import com.purpleindustries.aicallnotes.storage.ArchiveStore
import java.time.Instant

class TranscriptionCoordinator(
    private val archive: ArchiveStore,
    private val models: ModelManager,
) {
    data class Outcome(val envelope: ArchiveEnvelope, val windows: Int, val state: String)

    fun transcribe(id: String, language: String): Outcome {
        val original = requireNotNull(archive.get(id)) { "Recording is no longer available" }
        require(original.native.audioObject != null) { "This record has no audio" }
        require(models.status().ready) { models.status().message }
        val segments = mutableListOf<com.purpleindustries.aicallnotes.core.TranscriptSegment>()
        var windows = 0
        SherpaTranscriber(models).use { engine ->
            val consume: (FloatArray) -> Unit = { samples ->
                segments += engine.transcribeWindow(id, windows, samples, language)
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
        if (segments.isEmpty()) return Outcome(original, windows, "no_speech_detected")
        val combined = original.segments.joinToString(" ") { it.text } + " " + segments.joinToString(" ") { it.text }
        val history = if (original.segments.isEmpty()) original.transcriptHistory else original.transcriptHistory + TranscriptRevision(
            revision = original.native.transcriptRevision,
            createdAt = Instant.now().toString(),
            source = original.native.engine ?: "user",
            segments = original.segments,
        )
        val updated = original.copy(
            native = original.native.copy(
                category = CallPolicy.categorize(combined),
                engine = "sherpa-onnx-2.0.4-whisper",
                transcriptRevision = original.native.transcriptRevision + 1,
            ),
            segments = segments.sortedBy { it.startMs },
            transcriptHistory = history,
        )
        archive.save(updated)
        return Outcome(requireNotNull(archive.get(id)), windows, "transcribed")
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
        val edited = original.segments.mapIndexed { index, segment ->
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
