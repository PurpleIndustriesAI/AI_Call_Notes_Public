package com.purpleindustries.aicallnotes

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.purpleindustries.aicallnotes.ui.CallNotesApp
import com.purpleindustries.aicallnotes.ui.CallNotesTheme

class MainActivity : ComponentActivity() {
    private val viewModel: ArchiveViewModel by viewModels()

    private val audioPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importAudio(uri, viewModel.state.value.pendingImportSource)
    }
    private val modelPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val role = viewModel.state.value.pendingModelRole
        if (uri != null && role != null) viewModel.importModel(role, uri)
    }
    private val contactPicker = registerForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        val id = viewModel.state.value.pendingContactId
        if (uri != null && id != null) viewModel.setContact(id, uri)
    }
    private val exportPicker = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val pending = viewModel.state.value.pendingExport
        if (uri != null && pending != null) viewModel.export(pending.first, uri, pending.second)
    }
    private var pendingRecoveryPassphrase: CharArray? = null
    private val recoveryExportPicker = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val passphrase = pendingRecoveryPassphrase
        pendingRecoveryPassphrase = null
        if (uri != null && passphrase != null) viewModel.exportRecoveryKey(uri, passphrase) else passphrase?.fill('\u0000')
    }
    private val recoveryImportPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val passphrase = pendingRecoveryPassphrase
        pendingRecoveryPassphrase = null
        if (uri != null && passphrase != null) viewModel.importRecoveryKey(uri, passphrase) else passphrase?.fill('\u0000')
    }
    private val driveAuthorization = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.let(viewModel::handleDriveRedirect)
    }
    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // A permission result never starts recording. A new explicit consent is needed.
        viewModel.microphonePermissionFinished(granted)
    }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) viewModel.permissionDenied("Notification")
    }
    private val phoneStatePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.setPhoneDetection(true) else viewModel.permissionDenied("Phone state")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel.cancelConsent()
        enableEdgeToEdge()
        setContent {
            CallNotesTheme {
                CallNotesApp(
                    viewModel = viewModel,
                    onImport = {
                        launchDocumentPicker {
                            audioPicker.launch(arrayOf("audio/*", "application/ogg", "video/mp4", "video/webm"))
                        }
                    },
                    onModelImport = { role ->
                        viewModel.prepareModel(role)
                        launchDocumentPicker { modelPicker.launch(arrayOf("*/*")) }
                    },
                    onExport = ::prepareExport,
                    onContact = { contactPicker.launch(null) },
                    onNotificationsPermission = ::requestNotificationPermission,
                    onAndroidNotificationSettings = ::openAndroidNotificationSettings,
                    onMicrophonePermission = ::requestMicrophonePermission,
                    onPhoneStatePermission = ::requestPhoneStatePermission,
                    onDriveConnect = { viewModel.driveAuthorizationIntent()?.let(driveAuthorization::launch) },
                    onDriveDisconnect = viewModel::disconnectDrive,
                    onDriveBackup = viewModel::backupDrive,
                    onDriveRestore = viewModel::restoreDrive,
                    onRecoveryExport = { passphrase ->
                        launchRecoveryPicker(passphrase) {
                            recoveryExportPicker.launch("ai-call-notes-recovery-key.acn")
                        }
                    },
                    onRecoveryImport = { passphrase ->
                        launchRecoveryPicker(passphrase) {
                            recoveryImportPicker.launch(arrayOf("application/octet-stream"))
                        }
                    },
                )
            }
        }
        handleIncoming(intent)
    }

    override fun onStop() {
        // Backgrounding invalidates only pending consent, not an active visible recording.
        viewModel.cancelConsent()
        super.onStop()
    }

    override fun onDestroy() {
        pendingRecoveryPassphrase?.fill('\u0000')
        pendingRecoveryPassphrase = null
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPhoneDetection()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncoming(intent)
    }

    private fun launchDocumentPicker(launch: () -> Unit): Boolean {
        try {
            launch()
            return true
        } catch (_: ActivityNotFoundException) {
            viewModel.documentPickerUnavailable()
        } catch (_: SecurityException) {
            viewModel.documentPickerUnavailable()
        }
        return false
    }

    private fun launchRecoveryPicker(passphrase: CharArray, launch: () -> Unit) {
        pendingRecoveryPassphrase?.fill('\u0000')
        pendingRecoveryPassphrase = passphrase
        if (!launchDocumentPicker(launch)) {
            passphrase.fill('\u0000')
            pendingRecoveryPassphrase = null
        }
    }

    private fun requestMicrophonePermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            viewModel.startRecordingAfterPermission()
        } else {
            // Do not carry consent through Android permission UI or recreation.
            viewModel.cancelConsent()
            runCatching { microphonePermission.launch(Manifest.permission.RECORD_AUDIO) }
                .onFailure { viewModel.microphonePermissionFinished(false) }
        }
    }

    private fun requestPhoneStatePermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            viewModel.setPhoneDetection(true)
        } else {
            phoneStatePermission.launch(Manifest.permission.READ_PHONE_STATE)
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun openAndroidNotificationSettings() {
        val settings = Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
        try {
            startActivity(settings)
        } catch (_: ActivityNotFoundException) {
            viewModel.notificationSettingsUnavailable()
        }
    }

    private fun prepareExport(id: String, format: String) {
        val envelope = viewModel.state.value.items.firstOrNull { it.record.id == id } ?: return
        viewModel.prepareExport(id, format)
        val base = (envelope.record.title ?: "call-${id.take(8)}").replace(Regex("[^A-Za-z0-9._ -]"), "_").take(100)
        val extension = when (format) {
            "audio" -> audioExtension(envelope.native.mediaType)
            "json" -> "json"
            "srt" -> "srt"
            "vtt" -> "vtt"
            else -> "txt"
        }
        launchDocumentPicker { exportPicker.launch("$base.$extension") }
    }

    @Suppress("DEPRECATION")
    private fun handleIncoming(source: Intent?) {
        if (source?.action != Intent.ACTION_SEND) return
        val text = source.getStringExtra(Intent.EXTRA_TEXT)
        val uri = if (Build.VERSION.SDK_INT >= 33) {
            source.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            source.getParcelableExtra(Intent.EXTRA_STREAM)
        } ?: source.clipData?.let { if (it.itemCount > 0) it.getItemAt(0).uri else null }
        when {
            uri != null -> {
                viewModel.prepareImport("other_import")
                viewModel.importAudio(uri, "other_import")
            }
            !text.isNullOrBlank() -> viewModel.importText(text)
            else -> viewModel.permissionDenied("Shared content")
        }
        source.action = null
        source.removeExtra(Intent.EXTRA_STREAM)
        source.removeExtra(Intent.EXTRA_TEXT)
    }

    private fun audioExtension(mime: String?): String = when (mime?.lowercase()) {
        "audio/wav", "audio/x-wav" -> "wav"
        "audio/mp4", "audio/aac" -> "m4a"
        "audio/mpeg" -> "mp3"
        "audio/ogg", "application/ogg" -> "ogg"
        "audio/webm", "video/webm" -> "webm"
        else -> "audio"
    }
}
