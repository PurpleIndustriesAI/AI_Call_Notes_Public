package com.purpleindustries.aicallnotes.storage

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.purpleindustries.aicallnotes.core.ArchiveEnvelope
import com.purpleindustries.aicallnotes.core.CallPolicy
import com.purpleindustries.aicallnotes.core.CallRecord
import com.purpleindustries.aicallnotes.core.Consent
import com.purpleindustries.aicallnotes.core.ConsentBasis
import com.purpleindustries.aicallnotes.core.IntegrityState
import com.purpleindustries.aicallnotes.core.NativeMetadata
import com.purpleindustries.aicallnotes.core.Quality
import com.purpleindustries.aicallnotes.core.RecordingChunk
import com.purpleindustries.aicallnotes.core.RecordingSession
import com.purpleindustries.aicallnotes.core.TranscriptProgress
import com.purpleindustries.aicallnotes.core.TranscriptSegment
import com.purpleindustries.aicallnotes.media.WavFile
import com.purpleindustries.aicallnotes.media.WavStreamInspector
import com.purpleindustries.aicallnotes.security.ObjectVault
import com.purpleindustries.aicallnotes.security.SecretVault
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.time.Instant
import java.util.Collections
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/**
 * Local-first encrypted archive. No customer audio, transcript or searchable index is written as plaintext.
 * File names contain only generated identifiers, not contact names or source-provided paths.
 */
class ArchiveStore(context: Context) {
    private val appContext = context.applicationContext
    private val root = File(appContext.noBackupFilesDir, "archive-v2")
    private val audioDirectory = File(root, "audio")
    private val metadataDirectory = File(root, "metadata")
    private val sessionsDirectory = File(root, "sessions")
    private val progressDirectory = File(root, "progress")
    private val vault = ObjectVault(SecretVault())
    private val json = Json {
        encodeDefaults = true
        explicitNulls = false
        ignoreUnknownKeys = false
    }
    private val _revision = MutableStateFlow(0L)
    val revision = _revision.asStateFlow()

    init {
        listOf(root, audioDirectory, metadataDirectory, sessionsDirectory).forEach {
            require(it.isDirectory || it.mkdirs()) { "Unable to initialize protected archive storage" }
        }
    }

    fun list(): List<ArchiveEnvelope> = metadataDirectory.listFiles { file ->
        file.isFile && file.name.endsWith(".json") && !file.name.contains(".tmp")
    }.orEmpty().sortedBy { it.name }.map(::readMetadata).sortedByDescending { it.record.createdAt }

    fun get(id: String): ArchiveEnvelope? {
        validateId(id)
        val file = metadataFile(id)
        return if (file.isFile) readMetadata(file) else null
    }

    @Synchronized
    fun importAudio(uri: Uri, sourceApp: String, requestedTitle: String? = null): ArchiveEnvelope {
        require(sourceApp in ALLOWED_SOURCES) { "Unknown recording source" }
        val mime = appContext.contentResolver.getType(uri).orEmpty().lowercase()
        require(mime.startsWith("audio/") || mime in CONTAINER_MIME_TYPES) { "Selected item is not supported audio" }
        val supplied = querySource(uri)
        if (supplied.size > ObjectVault.MAX_OBJECT_BYTES) throw IOException("Recording exceeds the 256 MiB import limit")
        val id = newId()
        val timestamp = now()
        val destination = audioFile(id)
        appContext.contentResolver.openInputStream(uri)?.use { input ->
            vault.encrypt(input, destination, audioAad(id), ObjectVault.MAX_OBJECT_BYTES)
        }?.let { receipt ->
            val title = requestedTitle?.trim()?.take(200)?.ifEmpty { null }
                ?: supplied.name.substringBeforeLast('.').take(200).ifBlank { "Imported recording" }
            val envelope = ArchiveEnvelope(
                record = CallRecord(
                    id = id,
                    sourceApp = sourceApp,
                    title = title,
                    detectionState = "ended",
                    captureState = "imported",
                    consent = Consent(status = "unknown", noticeMode = "not_documented"),
                    quality = Quality(
                        state = IntegrityState.VERIFYING.name,
                        sha256 = receipt.sha256,
                        byteCount = receipt.plaintextBytes,
                        coverage = "unknown_coverage",
                        warnings = listOf("verification_pending"),
                    ),
                    createdAt = timestamp,
                    updatedAt = timestamp,
                ),
                native = NativeMetadata(
                    audioObject = destination.name,
                    mediaType = mime,
                    syncState = "local_only",
                ),
            )
            save(envelope)
            return envelope
        } ?: throw IOException("Unable to open the selected recording")
    }

    @Synchronized
    fun importTranscript(text: String, title: String = "Imported transcript"): ArchiveEnvelope {
        require(text.isNotBlank()) { "Transcript is empty" }
        require(text.length <= 2_000_000) { "Transcript exceeds the text import limit" }
        val id = newId()
        val timestamp = now()
        val segment = TranscriptSegment(id, 0, 0, 0, text.trim(), engine = "user_imported_text")
        val envelope = ArchiveEnvelope(
            record = CallRecord(
                id = id,
                sourceApp = "text_import",
                title = title.take(200),
                detectionState = "unknown",
                captureState = "transcript_only",
                consent = Consent(status = "unknown", noticeMode = "not_documented"),
                quality = Quality(state = IntegrityState.UNKNOWN.name, coverage = "unknown_coverage"),
                tags = emptyList(),
                createdAt = timestamp,
                updatedAt = timestamp,
            ),
            native = NativeMetadata(category = CallPolicy.categorize(text)),
            segments = listOf(segment),
        )
        save(envelope)
        return envelope
    }

    @Synchronized
    fun recordDetectedPhoneCall(direction: String): ArchiveEnvelope {
        require(direction in setOf("incoming", "unknown"))
        val id = newId()
        val timestamp = now()
        val envelope = ArchiveEnvelope(
            record = CallRecord(
                id = id,
                sourceApp = "phone_android",
                direction = direction,
                title = "Phone call detected — not recorded",
                detectionState = if (direction == "incoming") "ringing" else "active",
                captureState = "not_recorded",
                consent = Consent(status = "unknown", noticeMode = "detection_only_no_audio"),
                quality = Quality(
                    state = IntegrityState.UNKNOWN.name,
                    coverage = "no_audio",
                    warnings = listOf("automatic_detection_only", "recording_not_attempted"),
                ),
                tags = listOf("automatic-detection", "not-recorded"),
                notes = "Android supplied only a cellular call-state event. No phone number, call log, contact identity, or audio was captured.",
                createdAt = timestamp,
                updatedAt = timestamp,
            ),
            native = NativeMetadata(notificationEnabled = false),
        )
        save(envelope)
        return envelope
    }

    @Synchronized
    fun updateDetectedPhoneCall(id: String, detectionState: String): ArchiveEnvelope {
        require(detectionState in setOf("active", "ended"))
        val original = requireNotNull(get(id)) { "The detected phone event is no longer available" }
        require(original.record.sourceApp == "phone_android" && original.record.captureState == "not_recorded") {
            "Only a detection-only phone event can be updated"
        }
        save(original.copy(record = original.record.copy(detectionState = detectionState)))
        return requireNotNull(get(id))
    }

    @Synchronized
    fun save(envelope: ArchiveEnvelope) {
        validateId(envelope.record.id)
        require(envelope.record.id.length == 36 && envelope.segments.all { it.callId == envelope.record.id }) {
            "Transcript ownership does not match the archive record"
        }
        val id = envelope.record.id
        val expectedAudio = envelope.native.audioObject
        require(expectedAudio == null || expectedAudio == audioFile(id).name) { "Invalid audio object reference" }
        val timestamped = envelope.copy(record = envelope.record.copy(updatedAt = now()))
        val file = metadataFile(id)
        val existing = if (file.isFile) readMetadata(file) else null
        fun comparable(value: ArchiveEnvelope) = value.copy(
            record = value.record.copy(updatedAt = ""),
            native = value.native.copy(syncState = ""),
        )
        val contentChanged = existing != null && comparable(existing) != comparable(timestamped)
        val stored = if (contentChanged) timestamped.copy(native = timestamped.native.copy(syncState = "local_only")) else timestamped
        val encoded = json.encodeToString(ArchiveEnvelope.serializer(), stored).toByteArray(Charsets.UTF_8)
        require(encoded.size <= ObjectVault.MAX_METADATA_BYTES) { "Metadata exceeds the encrypted object limit" }
        vault.encryptBytes(encoded, file, metadataAad(id))
        _revision.value++
    }

    /** Changes the newest version, so nothing is lost that was saved in the meantime. */
    @Synchronized
    fun update(id: String, change: (ArchiveEnvelope) -> ArchiveEnvelope): ArchiveEnvelope {
        save(change(requireNotNull(get(id)) { "Recording is no longer available" }))
        return requireNotNull(get(id))
    }

    /** The finished part of a transcript, encrypted like everything else. */
    fun saveProgress(id: String, progress: TranscriptProgress) {
        require(progressDirectory.isDirectory || progressDirectory.mkdirs()) { "Unable to save the transcript" }
        vault.encryptBytes(json.encodeToString(TranscriptProgress.serializer(), progress).toByteArray(), progressFile(id), progressAad(id))
    }

    fun loadProgress(id: String): TranscriptProgress? = progressFile(id).takeIf(File::isFile)?.let { file ->
        runCatching { json.decodeFromString(TranscriptProgress.serializer(), vault.decryptBytes(file, progressAad(id)).decodeToString()) }.getOrNull()
    }

    fun clearProgress(id: String) {
        progressFile(id).delete()
    }

    @Synchronized
    fun delete(id: String) {
        validateId(id)
        clearProgress(id)
        audioFile(id).delete()
        metadataFile(id).delete()
        sessionDirectory(id).deleteRecursively()
        _revision.value++
    }

    fun exportAudio(id: String, destination: Uri) {
        val envelope = requireNotNull(get(id)) { "Recording is no longer available" }
        requireNotNull(envelope.native.audioObject) { "This record has no audio" }
        val output = appContext.contentResolver.openOutputStream(destination, "wt")
            ?: throw IOException("Unable to open the export destination")
        output.use {
            val receipt = vault.decryptTo(audioFile(id), audioAad(id), it)
            val expected = envelope.record.quality.sha256
            require(expected != null && constantTimeHexEquals(expected, receipt.sha256)) {
                "Integrity check failed; plaintext export was not verified"
            }
        }
    }

    fun exportMetadata(id: String, destination: Uri) {
        val envelope = requireNotNull(get(id)) { "Recording is no longer available" }
        val plaintext = json.encodeToString(ArchiveEnvelope.serializer(), envelope).toByteArray(Charsets.UTF_8)
        writeExport(destination, plaintext)
    }

    fun exportTranscript(id: String, destination: Uri, format: String) {
        val envelope = requireNotNull(get(id)) { "Recording is no longer available" }
        val plaintext = when (format.lowercase()) {
            "txt" -> CallPolicy.transcriptText(envelope.segments)
            "srt" -> CallPolicy.srt(envelope.segments)
            "vtt" -> CallPolicy.vtt(envelope.segments)
            else -> throw IllegalArgumentException("Unsupported transcript export format")
        }
        require(plaintext.isNotBlank()) { "There is no transcript to export" }
        writeExport(destination, plaintext.toByteArray(Charsets.UTF_8))
    }

    fun decryptedAudio(id: String): InputStream {
        requireNotNull(get(id)?.native?.audioObject) { "This record has no audio" }
        return vault.openDecrypted(audioFile(id), audioAad(id))
    }

    fun portableMetadata(id: String): ByteArray {
        val envelope = requireNotNull(get(id))
        return json.encodeToString(ArchiveEnvelope.serializer(), envelope).toByteArray(Charsets.UTF_8)
    }

    @Synchronized
    fun restoreBackup(metadata: ByteArray, audio: InputStream?): ArchiveEnvelope {
        require(metadata.size <= ObjectVault.MAX_METADATA_BYTES) { "Remote metadata is too large" }
        var incoming = json.decodeFromString(ArchiveEnvelope.serializer(), metadata.decodeToString())
        validateId(incoming.record.id)
        val existing = get(incoming.record.id)
        if (existing != null) {
            val sameAudio = existing.record.quality.sha256 == incoming.record.quality.sha256
            val sameRevision = existing.native.transcriptRevision == incoming.native.transcriptRevision
            if (sameAudio && sameRevision && existing.record.notes == incoming.record.notes) return existing
            val replacementId = newId()
            incoming = incoming.copy(
                record = incoming.record.copy(
                    id = replacementId,
                    title = "${incoming.record.title ?: "Recovered record"} (conflict copy)".take(200),
                ),
                native = incoming.native.copy(audioObject = incoming.native.audioObject?.let { "$replacementId.audio" }, syncState = "restored_conflict"),
                segments = incoming.segments.map { it.copy(callId = replacementId) },
            )
        }
        val id = incoming.record.id
        if (incoming.native.audioObject != null) {
            requireNotNull(audio) { "Remote audio is missing" }
            val receipt = vault.encrypt(audio, audioFile(id), audioAad(id), ObjectVault.MAX_OBJECT_BYTES)
            require(incoming.record.quality.sha256?.equals(receipt.sha256, true) == true) { "Restored audio failed its original SHA-256 check" }
            incoming = incoming.copy(native = incoming.native.copy(audioObject = audioFile(id).name))
        }
        try {
            save(incoming.copy(native = incoming.native.copy(syncState = "restored_local")))
        } catch (error: Throwable) {
            audioFile(id).delete()
            throw error
        }
        return requireNotNull(get(id))
    }

    /** Decrypts into an anonymous in-memory descriptor, never a plaintext filesystem file. */
    fun <T> withDecryptedAudio(id: String, block: (java.io.FileDescriptor, Long) -> T): T {
        val envelope = requireNotNull(get(id)) { "Recording is no longer available" }
        requireNotNull(envelope.native.audioObject) { "This record has no audio" }
        val descriptor = android.system.Os.memfd_create("ai-call-notes-playback", 0)
        try {
            val output = java.io.FileOutputStream(descriptor)
            val receipt = vault.decryptTo(audioFile(id), audioAad(id), output)
            output.flush()
            require(envelope.record.quality.sha256?.equals(receipt.sha256, ignoreCase = true) == true) {
                "Audio failed its integrity check"
            }
            android.system.Os.lseek(descriptor, 0, android.system.OsConstants.SEEK_SET)
            return block(descriptor, receipt.plaintextBytes)
        } finally {
            android.system.Os.close(descriptor)
        }
    }

    @Synchronized
    fun startSession(basis: ConsentBasis): RecordingSession {
        val session = RecordingSession(newId(), now(), consentBasis = basis.stored)
        saveSession(session)
        return session
    }

    @Synchronized
    fun appendSessionChunk(id: String, pcm: ByteArray) {
        validateId(id)
        require(pcm.isNotEmpty() && pcm.size % 2 == 0 && pcm.size <= MAX_CHUNK_BYTES) { "Invalid recording chunk" }
        val directory = sessionDirectory(id)
        require(directory.isDirectory) { "Recording session is unavailable" }
        val current = readSession(id)
        check(current.state == "recording") { "Recording session is already finalized" }
        val index = current.chunks.size
        val samples = pcm.size / 2
        val chunk = RecordingChunk(index, samples, chunkName(index, samples))
        vault.encryptBytes(pcm, File(directory, chunk.file), chunkAad(id, index))
        saveSession(current.copy(chunks = current.chunks + chunk))
    }

    @Synchronized
    fun finalizeSession(id: String, interrupted: Boolean): ArchiveEnvelope {
        val session = scanSession(id)
        val existing = get(id)
        if (existing != null && existing.record.captureState != "recording") return existing
        val timestamp = now()
        if (session.chunks.isEmpty()) {
            val failed = ArchiveEnvelope(
                record = CallRecord(
                    id = id,
                    sourceApp = "app_owned",
                    title = "Empty microphone session",
                    detectionState = "ended",
                    captureState = "failed",
                    consent = Consent("granted", session.consentBasis),
                    quality = Quality(IntegrityState.FAILED.name, coverage = "unknown_coverage", warnings = listOf("no_audio_samples")),
                    createdAt = session.createdAt,
                    updatedAt = timestamp,
                ),
            )
            save(failed)
            sessionDirectory(id).deleteRecursively()
            return failed
        }
        val samples = session.chunks.sumOf { it.samples.toLong() }
        require(samples * 2 + 44 <= ObjectVault.MAX_OBJECT_BYTES) { "Recording exceeds the storage limit" }
        val pieces = ArrayList<InputStream>(session.chunks.size + 1)
        pieces += ByteArrayInputStream(WavFile.header((samples * 2).toInt()))
        session.chunks.forEach { chunk ->
            val bytes = vault.decryptBytes(File(sessionDirectory(id), chunk.file), chunkAad(id, chunk.index), MAX_CHUNK_BYTES.toLong())
            require(bytes.size == chunk.samples * 2) { "Recording chunk length mismatch" }
            pieces += ByteArrayInputStream(bytes)
        }
        val audio = audioFile(id)
        val receipt = SequenceInputStream(Collections.enumeration(pieces)).use { input ->
            vault.encrypt(input, audio, audioAad(id), ObjectVault.MAX_OBJECT_BYTES)
        }
        var envelope = ArchiveEnvelope(
            record = CallRecord(
                id = id,
                sourceApp = "app_owned",
                title = if (interrupted) "Recovered microphone session" else "Microphone session",
                detectionState = "ended",
                captureState = if (interrupted) "recorded" else "recorded",
                consent = Consent("granted", session.consentBasis),
                quality = Quality(
                    state = IntegrityState.VERIFYING.name,
                    sha256 = receipt.sha256,
                    byteCount = receipt.plaintextBytes,
                    coverage = "unknown_coverage",
                    warnings = if (interrupted) listOf("interrupted_recording") else emptyList(),
                ),
                createdAt = session.createdAt,
                updatedAt = timestamp,
            ),
            native = NativeMetadata(
                audioObject = audio.name,
                mediaType = "audio/wav",
                durationMs = samples * 1000 / 16_000,
            ),
        )
        save(envelope)
        envelope = verifyOwnRecording(id, interrupted)
        sessionDirectory(id).deleteRecursively()
        return envelope
    }

    fun recoverInterruptedSessions(): List<Result<ArchiveEnvelope>> = sessionDirectories().map { directory ->
        runCatching { finalizeSession(directory.name, interrupted = true) }
    }

    private fun verifyOwnRecording(id: String, interrupted: Boolean): ArchiveEnvelope {
        val envelope = requireNotNull(get(id))
        val digest = MessageDigest.getInstance("SHA-256")
        val inspection = DigestInputStream(decryptedAudio(id), digest).use(WavStreamInspector::inspect)
        val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
        require(constantTimeHexEquals(envelope.record.quality.sha256.orEmpty(), actualHash)) { "Recording hash mismatch" }
        val warnings = (envelope.record.quality.warnings + inspection.warnings - "verification_pending").distinct()
        val verified = envelope.copy(
            record = envelope.record.copy(
                quality = envelope.record.quality.copy(
                    state = if (interrupted) IntegrityState.PARTIAL.name else IntegrityState.VERIFIED.name,
                    warnings = warnings,
                ),
            ),
            native = envelope.native.copy(durationMs = inspection.durationMs),
        )
        save(verified)
        return verified
    }

    private fun writeExport(destination: Uri, bytes: ByteArray) {
        val output = appContext.contentResolver.openOutputStream(destination, "wt")
            ?: throw IOException("Unable to open the export destination")
        output.use { it.write(bytes) }
    }

    private fun saveSession(session: RecordingSession) {
        val directory = sessionDirectory(session.id)
        require(directory.isDirectory || directory.mkdirs()) { "Unable to create recording session" }
        val bytes = json.encodeToString(RecordingSession.serializer(), session).toByteArray()
        vault.encryptBytes(bytes, File(directory, "session.acn"), sessionAad(session.id))
    }

    private fun readSession(id: String): RecordingSession {
        val bytes = vault.decryptBytes(File(sessionDirectory(id), "session.acn"), sessionAad(id))
        return json.decodeFromString(RecordingSession.serializer(), bytes.decodeToString())
    }

    private fun scanSession(id: String): RecordingSession {
        val current = readSession(id)
        val directory = sessionDirectory(id)
        val recovered = directory.listFiles().orEmpty().mapNotNull { file ->
            CHUNK_PATTERN.matchEntire(file.name)?.destructured?.let { (index, samples) ->
                RecordingChunk(index.toInt(), samples.toInt(), file.name)
            }
        }.sortedBy { it.index }
        require(recovered.indices.all { recovered[it].index == it }) { "Recording has a missing chunk" }
        if (recovered != current.chunks) saveSession(current.copy(chunks = recovered))
        return current.copy(chunks = recovered)
    }

    private fun sessionDirectories(): List<File> = sessionsDirectory.listFiles { file ->
        file.isDirectory && ID_PATTERN.matches(file.name)
    }.orEmpty().sortedBy { it.name }

    private fun readMetadata(file: File): ArchiveEnvelope {
        val id = file.name.removeSuffix(".json")
        validateId(id)
        val bytes = vault.decryptBytes(file, metadataAad(id))
        val decoded = json.decodeFromString(ArchiveEnvelope.serializer(), bytes.decodeToString())
        require(decoded.record.id == id) { "Encrypted metadata identifier mismatch" }
        return decoded
    }

    private fun querySource(uri: Uri): SourceDescription {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                return SourceDescription(
                    name = if (nameIndex >= 0 && !cursor.isNull(nameIndex)) cursor.getString(nameIndex) else "Imported recording",
                    size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else -1,
                )
            }
        }
        return SourceDescription("Imported recording", -1)
    }

    private data class SourceDescription(val name: String, val size: Long)

    private fun audioFile(id: String) = File(audioDirectory, "$id.audio")
    private fun metadataFile(id: String) = File(metadataDirectory, "$id.json")
    private fun sessionDirectory(id: String) = File(sessionsDirectory, id)
    private fun audioAad(id: String) = "ai-call-notes/audio/$id"
    private fun metadataAad(id: String) = "ai-call-notes/metadata/$id"
    private fun progressFile(id: String): File { validateId(id); return File(progressDirectory, "$id.acn") }
    private fun progressAad(id: String) = "ai-call-notes/progress/$id"
    private fun sessionAad(id: String) = "ai-call-notes/session/$id"
    private fun chunkAad(id: String, index: Int) = "ai-call-notes/session/$id/chunk/$index"
    private fun chunkName(index: Int, samples: Int) = "%06d-%08d.acn".format(index, samples)
    private fun newId() = UUID.randomUUID().toString()
    private fun now() = Instant.now().toString()

    private fun validateId(id: String) = require(ID_PATTERN.matches(id)) { "Invalid archive identifier" }

    private fun constantTimeHexEquals(expected: String, actual: String): Boolean {
        if (expected.length != 64 || actual.length != 64) return false
        return MessageDigest.isEqual(expected.lowercase().toByteArray(), actual.lowercase().toByteArray())
    }

    companion object {
        private const val MAX_CHUNK_BYTES = 5 * 16_000 * 2
        private val ID_PATTERN = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        private val CHUNK_PATTERN = Regex("([0-9]{6})-([0-9]{8})\\.acn")
        private val ALLOWED_SOURCES = setOf("phone_android", "whatsapp", "discord", "teams", "zoom", "other_import")
        private val CONTAINER_MIME_TYPES = setOf("application/ogg", "video/mp4", "video/webm", "application/octet-stream")
    }
}
