package com.purpleindustries.aicallnotes.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Consent(
    val status: String = "unknown",
    @SerialName("notice_mode") val noticeMode: String? = null,
    val jurisdiction: String? = null,
)

@Serializable
data class Quality(
    val state: String = "VERIFYING",
    val sha256: String? = null,
    @SerialName("byte_count") val byteCount: Long? = null,
    val coverage: String = "unknown_coverage",
    val warnings: List<String> = emptyList(),
    val confidence: Double? = null,
)

@Serializable
data class CallRecord(
    val id: String,
    @SerialName("source_app") val sourceApp: String,
    @SerialName("provider_event_id") val providerEventId: String? = null,
    val direction: String = "unknown",
    val title: String? = null,
    @SerialName("detection_state") val detectionState: String = "suspected",
    @SerialName("capture_state") val captureState: String = "not_started",
    val consent: Consent = Consent(),
    val quality: Quality = Quality(),
    val tags: List<String> = emptyList(),
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
)

@Serializable
data class TranscriptSegment(
    @SerialName("call_id") val callId: String,
    val index: Int,
    @SerialName("start_ms") val startMs: Long,
    @SerialName("end_ms") val endMs: Long,
    val text: String,
    val speaker: String = "unknown",
    val engine: String,
    val confidence: Double? = null,
)

@Serializable
data class NativeMetadata(
    val audioObject: String? = null,
    val mediaType: String? = null,
    val durationMs: Long? = null,
    val contactName: String? = null,
    val contactLookupKey: String? = null,
    val summary: String = "",
    val category: String = "other",
    val engine: String? = null,
    val transcriptRevision: Int = 0,
    val syncState: String = "local_only",
    val retentionDays: Int? = null,
    val notificationEnabled: Boolean = true,
)

/** A transcript that is not finished yet. */
@Serializable
data class TranscriptProgress(
    val language: String,
    val windows: Int,
    val segments: List<TranscriptSegment>,
)

@Serializable
data class TranscriptRevision(
    val revision: Int,
    val createdAt: String,
    val source: String,
    val segments: List<TranscriptSegment>,
)

@Serializable
data class ArchiveEnvelope(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    val record: CallRecord,
    val native: NativeMetadata = NativeMetadata(),
    val segments: List<TranscriptSegment> = emptyList(),
    val transcriptHistory: List<TranscriptRevision> = emptyList(),
)

@Serializable
data class RecordingChunk(
    val index: Int,
    val samples: Int,
    val file: String,
)

@Serializable
data class RecordingSession(
    val id: String,
    val createdAt: String,
    val chunks: List<RecordingChunk> = emptyList(),
    val state: String = "recording",
    val consentBasis: String = "manual_confirmation",
)

enum class IntegrityState { VERIFYING, VERIFIED, PARTIAL, FAILED, UNKNOWN }
