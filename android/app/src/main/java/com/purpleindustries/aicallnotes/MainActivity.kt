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
import com.purpleindustries.aicallnotes.ai.CallNotesPrompt
import com.purpleindustries.aicallnotes.processing.AutomaticNotes
import com.purpleindustries.aicallnotes.ui.AiActions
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
                    ai = aiActions(),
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

    private fun aiActions() = AiActions(
        getSpeech = viewModel::getSpeech,
        importModel = { role ->
            viewModel.prepareModel(role)
            launchDocumentPicker { modelPicker.launch(arrayOf("*/*")) }
        },
        automaticTranscript = viewModel::setAutomaticTranscript,
        connectChatGpt = { viewModel.connectChatGpt(::openBrowser, ::returnToApp) },
        cancelChatGpt = viewModel::cancelChatGpt,
        disconnectChatGpt = viewModel::disconnectChatGpt,
        automaticChatGpt = viewModel::setAutomaticChatGpt,
        manageUsage = { runCatching { openBrowser(CHATGPT_USAGE) }.onFailure { viewModel.shareUnavailable("This phone has no browser") } },
        writeNotes = viewModel::writeNotes,
        askClaude = ::askClaude,
        shareNotes = { id -> envelope(id)?.let { shareText("${it.record.title.orEmpty()}\n\n${it.native.summary}", null) } },
    )

    private fun envelope(id: String) = viewModel.state.value.items.firstOrNull { it.record.id == id }

    /** The browser of the person, never an app that also answers to this address. The tab opens above this app. */
    private fun openBrowser(address: String) {
        val anyPage = Intent(Intent.ACTION_VIEW, Uri.parse("https://")).addCategory(Intent.CATEGORY_BROWSABLE)
        val browser = packageManager.resolveActivity(anyPage, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val page = Intent(Intent.ACTION_VIEW, Uri.parse(address)).addCategory(Intent.CATEGORY_BROWSABLE)
            .putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })
        if (browser != null && browser != "android") page.setPackage(browser)
        try {
            startActivity(page)
        } catch (_: ActivityNotFoundException) {
            throw IllegalStateException("This phone has no browser for the sign in")
        }
    }

    /** Closes the browser tab. If Android refuses it, the page itself says that the person can go back. */
    private fun returnToApp() {
        runCatching {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
    }

    private fun askClaude(id: String) {
        val transcript = envelope(id)?.let(AutomaticNotes::transcriptText).orEmpty()
        if (transcript.length > MAX_SHARED_TEXT) {
            viewModel.shareUnavailable("This transcript is too long to share. Take a TXT copy out and add it in Claude")
            return
        }
        shareText(CallNotesPrompt.shareText(transcript), CLAUDE_APP)
    }

    private fun shareText(text: String, app: String?) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        val direct = app?.let { Intent(send).setPackage(it) }?.takeIf { it.resolveActivity(packageManager) != null }
        try {
            startActivity(direct ?: Intent.createChooser(send, null).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(componentName)))
        } catch (_: ActivityNotFoundException) {
            viewModel.shareUnavailable("No app on this phone can take the text")
        }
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

    private companion object {
        const val CHATGPT_USAGE = "https://chatgpt.com/settings/usage"
        const val CLAUDE_APP = "com.anthropic.claude"
        const val MAX_SHARED_TEXT = 200_000
    }
}
