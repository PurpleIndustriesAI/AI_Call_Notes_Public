package com.purpleindustries.aicallnotes.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingNoticeTest {
    @Test fun theDetailedNoticeIsTheDefault() =
        assertEquals(RecordingNotice.DETAILED, RecordingNotice.of(RecordingNotice.DEFAULT_DETAILED))

    @Test fun theQuietNoticeHasNoTimerAndStaysOffTheLockScreen() {
        val quiet = RecordingNotice.of(detailed = false)
        assertFalse(quiet.showsTimer)
        assertFalse(quiet.showsOnLockScreen)
        assertTrue(RecordingNotice.DETAILED.showsTimer)
    }

    /** Android fixes the importance of a channel when it is created, so each choice needs its own. */
    @Test fun eachChoiceHasItsOwnChannel() =
        assertNotEquals(RecordingNotice.DETAILED.channelId, RecordingNotice.QUIET.channelId)
}
