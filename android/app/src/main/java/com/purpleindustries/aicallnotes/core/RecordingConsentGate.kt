package com.purpleindustries.aicallnotes.core

/** Astra via OpenAI ChatGPT, model variant not reported.
 * Process-memory, single-use UI consent. No recording or external action.
 */
internal class RecordingConsentGate {
    private enum class Phase { Idle, Reviewing, Confirmed }
    private var phase = Phase.Idle

    @Synchronized fun begin() {
        phase = Phase.Reviewing
    }

    @Synchronized fun confirm(): Boolean {
        if (phase != Phase.Reviewing) return false
        phase = Phase.Confirmed
        return true
    }

    @Synchronized fun consume(): Boolean {
        val confirmed = phase == Phase.Confirmed
        phase = Phase.Idle
        return confirmed
    }

    @Synchronized fun clear() {
        phase = Phase.Idle
    }
}
