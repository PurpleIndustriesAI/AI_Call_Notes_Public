package com.purpleindustries.aicallnotes.ui

import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlainWordsTest {
    @Test fun storedWordsAreNotShownAsTheyAre() {
        assertEquals("This phone's microphone", PlainWords.source("app_owned"))
        assertEquals("Saved and checked", PlainWords.state("VERIFIED"))
        listOf("short_audio", "very_low_level", "mostly_silent", "long_near_silence", "clipping", "interrupted_recording", "a_new_warning")
            .forEach { assertFalse(PlainWords.warning(it).contains('_')) }
    }

    @Test fun aTimeIsShownForThePlaceOfThePhone() {
        val shown = PlainWords.time("2026-12-19T18:51:20.405585Z", ZoneId.of("America/Los_Angeles"), Locale.US)
        assertTrue(shown, shown.contains("Dec 19, 2026") && shown.contains("10:51"))
        assertEquals("no time", PlainWords.time("no time"))
    }

    @Test fun aRecordingSaysWhoAgreed() {
        assertEquals("you agreed, in person", PlainWords.consent("granted", "one_party_in_person"))
        assertEquals("everybody on the call agreed", PlainWords.consent("granted", "all_parties_phone_call"))
        assertEquals("confirmed", PlainWords.consent("granted", "manual_confirmation"))
        assertEquals("not documented", PlainWords.consent("unknown", "one_party_in_person"))
    }
}
