package com.purpleindustries.aicallnotes.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Astra via OpenAI ChatGPT. Pure synthetic state tests, no Android service. */
class RecordingConsentGateTest {
    @Test fun idleCannotAuthorize() {
        val gate=RecordingConsentGate()
        assertFalse(gate.confirm())
        assertFalse(gate.consume())
    }
    @Test fun oneFreshReviewOneUse() {
        val gate=RecordingConsentGate()
        gate.begin()
        assertTrue(gate.confirm())
        assertTrue(gate.consume())
        assertFalse(gate.consume())
        assertFalse(gate.confirm())
    }
    @Test fun unconfirmedReviewCannotAuthorize() {
        val gate=RecordingConsentGate()
        gate.begin()
        assertFalse(gate.consume())
        assertFalse(gate.confirm())
    }
    @Test fun cancelClearsReviewOrConfirmation() {
        val gate=RecordingConsentGate()
        gate.begin()
        gate.clear()
        assertFalse(gate.confirm())
        gate.begin()
        assertTrue(gate.confirm())
        gate.clear()
        assertFalse(gate.consume())
    }
    @Test fun recreatedOrDeniedCannotReuse() {
        val gate=RecordingConsentGate()
        gate.begin()
        assertTrue(gate.confirm())
        gate.clear()
        assertFalse(gate.consume())
        gate.begin()
        assertTrue(gate.confirm())
        assertTrue(gate.consume())
    }
    @Test fun newReviewDoesNotCarryOldConfirmation() {
        val gate=RecordingConsentGate()
        gate.begin()
        assertTrue(gate.confirm())
        gate.begin()
        assertFalse(gate.consume())
    }
    @Test fun duplicateConfirmIsNotAnotherAuthorization() {
        val gate=RecordingConsentGate()
        gate.begin()
        assertTrue(gate.confirm())
        assertFalse(gate.confirm())
        assertTrue(gate.consume())
        assertFalse(gate.consume())
    }
}
