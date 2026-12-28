package com.purpleindustries.aicallnotes.core

import java.time.Instant

data class SourceCapability(
    val source: String,
    val detection: String,
    val audio: String,
    val explanation: String,
)

object CallPolicy {
    val sources = listOf(
        SourceCapability("This phone's microphone", "Not needed", "Recorded by this app", "You start and stop it yourself, after you confirm that everybody agreed. It is not a way to record phone calls."),
        SourceCapability("Phone calls", "Only if you switch it on in Settings", "Share it from your phone's own recorder", "Android gives no app the sound of a phone call. Many phones can record calls themselves, depending on country and carrier."),
        SourceCapability("WhatsApp", "No", "Share a file that you have", "The sound of a WhatsApp call cannot be recorded by another app."),
        SourceCapability("Discord", "No", "Share a file that you may use", "The sound of a Discord call cannot be recorded by another app."),
        SourceCapability("Microsoft Teams", "No", "Share the meeting's recording or transcript", "Use the recording that Teams made with everybody's knowledge."),
        SourceCapability("Zoom", "No", "Share the meeting's recording or transcript", "Use the recording that Zoom made with everybody's knowledge."),
    )

    fun canStartOwnRecording(consent: Consent, source: String, emergency: Boolean): Boolean =
        source == "app_owned" && consent.status == "granted" && !emergency

    fun recoverInterrupted(envelope: ArchiveEnvelope, audioVerified: Boolean, now: String): ArchiveEnvelope {
        if (envelope.record.captureState != "recording") return envelope
        return envelope.copy(
            record = envelope.record.copy(
                captureState = if (audioVerified) "recorded" else "failed",
                detectionState = "ended",
                updatedAt = now,
                quality = envelope.record.quality.copy(
                    state = IntegrityState.PARTIAL.name,
                    warnings = (envelope.record.quality.warnings + "interrupted_recording").distinct(),
                ),
            ),
        )
    }

    fun categorize(text: String): String {
        val value = text.lowercase()
        val categories = listOf(
            "appointments" to listOf("appointment", "schedule", "booking", "calendar"),
            "finance" to listOf("invoice", "payment", "refund", "budget", "bank"),
            "legal" to listOf("contract", "attorney", "legal", "agreement"),
            "technical support" to listOf("error", "bug", "support", "repair", "troubleshoot"),
            "customer service" to listOf("customer", "order", "delivery", "return"),
            "sales" to listOf("quote", "proposal", "pricing", "purchase"),
            "spam" to listOf("free prize", "act now", "gift card"),
        )
        return categories.firstOrNull { (_, words) -> words.any(value::contains) }?.first ?: "other"
    }

    fun search(envelopes: List<ArchiveEnvelope>, query: String): List<ArchiveEnvelope> {
        val terms = query.trim().lowercase().split(Regex("\\s+")).filter(String::isNotEmpty)
        if (terms.isEmpty()) return envelopes.sortedByDescending { it.record.createdAt }
        return envelopes.filter { envelope ->
            val searchable = buildString {
                append(envelope.record.title.orEmpty()).append(' ')
                append(envelope.record.notes.orEmpty()).append(' ')
                append(envelope.record.tags.joinToString(" ")).append(' ')
                append(envelope.native.contactName.orEmpty()).append(' ')
                append(envelope.native.category).append(' ')
                append(envelope.native.summary).append(' ')
                append(envelope.segments.joinToString(" ") { it.text })
            }.lowercase()
            terms.all(searchable::contains)
        }.sortedByDescending { it.record.createdAt }
    }

    fun retentionExpired(envelope: ArchiveEnvelope, now: Instant, defaultDays: Int): Boolean {
        val days = envelope.native.retentionDays ?: defaultDays
        if (days <= 0) return false
        val created = runCatching { Instant.parse(envelope.record.createdAt) }.getOrNull() ?: return false
        return created.plusSeconds(days.toLong() * 86_400).isBefore(now)
    }

    fun transcriptText(segments: List<TranscriptSegment>): String =
        segments.sortedWith(compareBy(TranscriptSegment::startMs, TranscriptSegment::index)).joinToString("\n") {
            "[${timestamp(it.startMs, '.')}] ${it.speaker}: ${it.text}"
        }

    fun srt(segments: List<TranscriptSegment>): String =
        segments.sortedWith(compareBy(TranscriptSegment::startMs, TranscriptSegment::index)).joinToString("\n") {
            "${it.index + 1}\n${timestamp(it.startMs, ',')} --> ${timestamp(it.endMs, ',')}\n${it.text}\n"
        }

    fun vtt(segments: List<TranscriptSegment>): String = "WEBVTT\n\n" +
        segments.sortedWith(compareBy(TranscriptSegment::startMs, TranscriptSegment::index)).joinToString("\n") {
            "${timestamp(it.startMs, '.')} --> ${timestamp(it.endMs, '.')}\n${it.text}\n"
        }

    private fun timestamp(milliseconds: Long, decimal: Char): String {
        require(milliseconds >= 0)
        val hours = milliseconds / 3_600_000
        val minutes = milliseconds % 3_600_000 / 60_000
        val seconds = milliseconds % 60_000 / 1_000
        val millis = milliseconds % 1_000
        return "%02d:%02d:%02d$decimal%03d".format(hours, minutes, seconds, millis)
    }
}
