package com.purpleindustries.aicallnotes

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.purpleindustries.aicallnotes.drive.DriveAuthManager
import com.purpleindustries.aicallnotes.drive.DriveSyncEngine
import com.purpleindustries.aicallnotes.recording.RecordingService
import com.purpleindustries.aicallnotes.security.RecoveryKeyManager
import com.purpleindustries.aicallnotes.storage.ArchiveStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CallNotesApplication : Application() {
    val archive: ArchiveStore by lazy { ArchiveStore(this) }
    val driveAuth: DriveAuthManager by lazy { DriveAuthManager(this) }
    val recoveryKeys: RecoveryKeyManager by lazy { RecoveryKeyManager(this) }
    val driveSync: DriveSyncEngine by lazy { DriveSyncEngine(this, archive, driveAuth, recoveryKeys) }
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(RecordingService.CHANNEL_ID, "Recording session", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Mandatory visible status for an app-owned microphone recording"
                setShowBadge(false)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(RESULTS_CHANNEL_ID, "Archive results", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Optional recording recovery and processing results"
            },
        )
        applicationScope.launch {
            val recovered = archive.recoverInterruptedSessions()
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
