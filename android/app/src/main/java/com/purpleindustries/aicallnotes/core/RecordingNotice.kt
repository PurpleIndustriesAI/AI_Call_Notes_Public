package com.purpleindustries.aicallnotes.core

/**
 * How this phone shows its owner that a recording runs. The owner chooses it in Settings.
 * Android itself requires a notification for a microphone service and draws its own microphone dot;
 * no choice here changes either one.
 */
enum class RecordingNotice(val channelId: String, val showsTimer: Boolean, val showsOnLockScreen: Boolean) {
    DETAILED("own-recording", showsTimer = true, showsOnLockScreen = true),
    QUIET("own-recording-quiet", showsTimer = false, showsOnLockScreen = false);

    companion object {
        const val PREFERENCE = "recordingNotice"
        const val DEFAULT_DETAILED = true

        fun of(detailed: Boolean): RecordingNotice = if (detailed) DETAILED else QUIET
    }
}
