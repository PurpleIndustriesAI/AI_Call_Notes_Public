package com.purpleindustries.aicallnotes

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import com.purpleindustries.aicallnotes.ai.ChatGptAuth
import com.purpleindustries.aicallnotes.ai.ChatGptNotes
import com.purpleindustries.aicallnotes.ai.ChatGptVault
import com.purpleindustries.aicallnotes.core.RecordingNotice
import com.purpleindustries.aicallnotes.drive.DriveAuthManager
import com.purpleindustries.aicallnotes.drive.DriveSyncEngine
import com.purpleindustries.aicallnotes.processing.AutomaticNotes
import com.purpleindustries.aicallnotes.recording.RecordingService
import com.purpleindustries.aicallnotes.security.RecoveryKeyManager
import com.purpleindustries.aicallnotes.storage.ArchiveStore
import com.purpleindustries.aicallnotes.transcription.ModelManager
import com.purpleindustries.aicallnotes.transcription.TranscriptionCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CallNotesApplication : Application() {
    val archive: ArchiveStore by lazy { ArchiveStore(this) }
    val driveAuth: DriveAuthManager by lazy { DriveAuthManager(this) }
    val recoveryKeys: RecoveryKeyManager by lazy { RecoveryKeyManager(this) }
    val driveSync: DriveSyncEngine by lazy { DriveSyncEngine(this, archive, driveAuth, recoveryKeys) }
    val models: ModelManager by lazy { ModelManager(this) }
    val transcription: TranscriptionCoordinator by lazy { TranscriptionCoordinator(archive, models) }
    val chatGpt: ChatGptAuth by lazy { ChatGptAuth(ChatGptVault(this)) }
    val chatGptNotes: ChatGptNotes by lazy { ChatGptNotes(chatGpt) }
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(RecordingNotice.DETAILED.channelId, "Recording session", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Status, timer and Stop button while this app records the microphone"
                setShowBadge(false)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(RecordingNotice.QUIET.channelId, "Recording session, quiet", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Silent status and Stop button, without a timer and not on the lock screen"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(RESULTS_CHANNEL_ID, "Archive results", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Optional recording recovery and processing results"
            },
        )
        applicationScope.launch {
            val recovered = archive.recoverInterruptedSessions()
            recovered.mapNotNull { it.getOrNull() }.forEach { AutomaticNotes.afterSaved(this@CallNotesApplication, it) }
            if (recovered.isNotEmpty()) {
                RecordingService.status.value = RecordingService.RecordingStatus(
                    active = false,
                    message = if (recovered.all { it.isSuccess }) {
                        "Interrupted sessions were recovered as partial recordings"
                    } else {
                        "Some interrupted sessions require attention"
                    },
                )
            }
        }
    }

    companion object {
        const val RESULTS_CHANNEL_ID = "archive-results"
    }
}
