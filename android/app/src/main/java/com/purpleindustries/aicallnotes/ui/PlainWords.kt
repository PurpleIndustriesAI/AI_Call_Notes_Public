package com.purpleindustries.aicallnotes.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** What the archive stores, in words for the person who uses the app. Unknown values stay readable. */
internal object PlainWords {
    private val sources = mapOf(
        "app_owned" to "This phone's microphone",
        "phone_android" to "Phone call",
        "whatsapp" to "WhatsApp",
        "discord" to "Discord",
        "teams" to "Teams",
        "zoom" to "Zoom",
        "text_import" to "Text",
        "other_import" to "Imported recording",
    )
    private val states = mapOf(
        "VERIFIED" to "Saved and checked",
        "VERIFYING" to "Check is running",
        "PARTIAL" to "Saved, but not complete",
        "FAILED" to "The check failed",
        "UNKNOWN" to "Not checked",
    )
    private val warnings = mapOf(
        "short_audio" to "The recording is very short",
        "very_low_level" to "The sound is very quiet",
        "mostly_silent" to "Mostly silence",
        "long_near_silence" to "There is a long silence",
        "clipping" to "The sound is too loud in places",
        "interrupted_recording" to "The recording was interrupted",
        "no_audio_samples" to "No sound was recorded",
        "automatic_detection_only" to "A call was noticed. Nothing was recorded",
        "recording_not_attempted" to "No recording was started",
        "verification_pending" to "The check is not finished",
    )
    private val consents = mapOf("granted" to "confirmed", "not_documented" to "not documented", "unknown" to "not documented")

    private val consentBases = mapOf(
        "one_party_in_person" to "you agreed, in person",
        "all_parties_phone_call" to "everybody on the call agreed",
    )

    fun source(value: String) = sources[value] ?: readable(value)
    fun state(value: String) = states[value] ?: readable(value)
    fun warning(value: String) = warnings[value] ?: readable(value)
    fun consent(value: String, basis: String? = null) =
        consentBases[basis]?.takeIf { value == "granted" } ?: consents[value] ?: readable(value)

    /** The stored time is UTC. A value that is no time is shown as it is. */
    fun time(value: String, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String = runCatching {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale).format(Instant.parse(value).atZone(zone))
    }.getOrDefault(value)

    private fun readable(value: String) = value.replace('_', ' ').lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
}
