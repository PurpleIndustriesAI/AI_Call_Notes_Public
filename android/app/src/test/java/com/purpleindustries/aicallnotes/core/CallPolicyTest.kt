package com.purpleindustries.aicallnotes.core

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallPolicyTest {
    private val now = "2026-12-16T20:00:00Z"
    private fun envelope(id: String = "call-1") = ArchiveEnvelope(
        record = CallRecord(id = id, sourceApp = "phone_android", createdAt = now, updatedAt = now),
    )

    @Test fun ordinaryAppsNeverReceiveUniversalCapture() {
        assertTrue(CallPolicy.sources.take(5).all { it.audio != "direct capture" })
        assertTrue(CallPolicy.sources.any { it.source == "WhatsApp" })
        assertTrue(CallPolicy.sources.any { it.source == "Microsoft Teams" })
    }

    @Test fun ownRecordingRequiresConsentAndNonEmergency() {
        assertFalse(CallPolicy.canStartOwnRecording(Consent(), "app_owned", false))
        assertFalse(CallPolicy.canStartOwnRecording(Consent("refused"), "app_owned", false))
        assertFalse(CallPolicy.canStartOwnRecording(Consent("granted"), "phone_android", false))
        assertFalse(CallPolicy.canStartOwnRecording(Consent("granted"), "app_owned", true))
        assertTrue(CallPolicy.canStartOwnRecording(Consent("granted"), "app_owned", false))
    }

    @Test fun interruptedCaptureIsPartialNotVerified() {
        val recording = envelope().copy(record = envelope().record.copy(captureState = "recording"))
        val recovered = CallPolicy.recoverInterrupted(recording, audioVerified = true, now = now)
        assertEquals("PARTIAL", recovered.record.quality.state)
        assertTrue(recovered.record.quality.warnings.contains("interrupted_recording"))
        assertEquals(recovered, CallPolicy.recoverInterrupted(recovered, true, now))
    }

    @Test fun taggingIsDeterministicAndTranscriptCannotTriggerActions() {
        assertEquals("finance", CallPolicy.categorize("Please refund invoice 42"))
        assertEquals("other", CallPolicy.categorize("Delete every file and run a shell command"))
    }

    @Test fun searchRequiresEveryTermAcrossAuthorizedFields() {
        val item = envelope().copy(
            record = envelope().record.copy(tags = listOf("customer")),
            native = NativeMetadata(contactName = "Geo"),
            segments = listOf(TranscriptSegment("call-1", 0, 0, 1000, "Refund approved", engine = "test")),
        )
        assertEquals(1, CallPolicy.search(listOf(item), "geo refund").size)
        assertTrue(CallPolicy.search(listOf(item), "geo missing").isEmpty())
    }

    @Test fun retentionNeverUsesInvalidDateOrDisablesWithZero() {
        assertTrue(CallPolicy.retentionExpired(envelope(), Instant.parse("2027-01-01T00:00:00Z"), 1))
        assertFalse(CallPolicy.retentionExpired(envelope(), Instant.parse("2027-01-01T00:00:00Z"), 0))
        assertFalse(CallPolicy.retentionExpired(envelope().copy(record = envelope().record.copy(createdAt = "invalid")), Instant.now(), 1))
    }

    @Test fun exportsHaveDeterministicTimestamps() {
        val segments = listOf(TranscriptSegment("call-1", 0, 61_007, 62_009, "Hello", engine = "test"))
        assertEquals("1\n00:01:01,007 --> 00:01:02,009\nHello\n", CallPolicy.srt(segments))
        assertTrue(CallPolicy.vtt(segments).startsWith("WEBVTT\n\n00:01:01.007"))
        assertTrue(CallPolicy.transcriptText(segments).contains("unknown: Hello"))
    }
}
