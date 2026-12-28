package com.purpleindustries.aicallnotes

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.purpleindustries.aicallnotes.contacts.ContactPicker
import com.purpleindustries.aicallnotes.core.ArchiveEnvelope
import com.purpleindustries.aicallnotes.core.CallPolicy
import com.purpleindustries.aicallnotes.core.ConsentBasis
import com.purpleindustries.aicallnotes.core.RecordingConsentGate
import com.purpleindustries.aicallnotes.core.RecordingNotice
import com.purpleindustries.aicallnotes.drive.DriveSyncWorker
import com.purpleindustries.aicallnotes.media.AudioPlayer
import com.purpleindustries.aicallnotes.processing.AutomaticNotes
import com.purpleindustries.aicallnotes.processing.SpeechSetup
import com.purpleindustries.aicallnotes.recording.RecordingService
import com.purpleindustries.aicallnotes.storage.ArchiveStore
import com.purpleindustries.aicallnotes.transcription.ModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ArchiveViewModel(application: Application) : AndroidViewModel(application) {
    data class UiState(
        val items: List<ArchiveEnvelope> = emptyList(),
        val selectedId: String? = null,
        val query: String = "",
        val busy: Boolean = false,
        val busyLabel: String = "",
        val error: String? = null,
        val notice: String? = null,
        val showConsent: Boolean = false,
        val pendingImportSource: String = "other_import",
        val pendingContactId: String? = null,
        val pendingModelRole: ModelManager.ModelFile? = null,
        val pendingExport: Pair<String, String>? = null,
        val recording: RecordingService.RecordingStatus = RecordingService.RecordingStatus(),
        val playback: AudioPlayer.State = AudioPlayer.State(),
        val modelStatus: ModelManager.Status = ModelManager.Status(false, "No local Whisper model imported"),
        val language: String = "en",
        val retentionDays: Int = 0,
        val notifications: Boolean = true,
        val detailedRecordingNotice: Boolean = RecordingNotice.DEFAULT_DETAILED,
        val phoneDetection: Boolean = false,
        val phoneDetectionError: String? = null,
        val speechSetup: SpeechSetup.State = SpeechSetup.State(),
        val automaticTranscript: Boolean = AutomaticNotes.DEFAULT,
        val automaticWork: String? = null,
        val chatGptConnected: Boolean = false,
        val chatGptEmail: String? = null,
        val chatGptConnecting: Boolean = false,
        val chatGptWelcome: Boolean = false,
        val automaticChatGpt: Boolean = AutomaticNotes.DEFAULT,
        val driveConfigured: Boolean = false,
        val driveConnected: Boolean = false,
    )

    private val recordingConsentGate = RecordingConsentGate()
    private var confirmedBasis = ConsentBasis.DEFAULT
    private val app = application as CallNotesApplication
    private val archive = app.archive
    private val models = app.models
    private val transcription = app.transcription
    private val player = AudioPlayer(archive)
    private val preferences = application.getSharedPreferences("settings", Application.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        UiState(
            language = preferences.getString("language", "en") ?: "en",
            retentionDays = preferences.getInt("retentionDays", 0),
            notifications = preferences.getBoolean("notifications", true),
            detailedRecordingNotice = preferences.getBoolean(RecordingNotice.PREFERENCE, RecordingNotice.DEFAULT_DETAILED),
            phoneDetection = preferences.getBoolean(com.purpleindustries.aicallnotes.detection.PhoneCallDetectionReceiver.PHONE_DETECTION_ENABLED, false),
            phoneDetectionError = preferences.getString(com.purpleindustries.aicallnotes.detection.PhoneCallDetectionReceiver.PHONE_DETECTION_ERROR, null),
            automaticTranscript = preferences.getBoolean(AutomaticNotes.TRANSCRIBE, AutomaticNotes.DEFAULT),
            automaticChatGpt = preferences.getBoolean(AutomaticNotes.CHATGPT, AutomaticNotes.DEFAULT),
            driveConfigured = app.driveAuth.configured,
            driveConnected = app.driveAuth.isConnected(),
        ),
    )
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            archive.revision.collect { refresh() }
        }
        viewModelScope.launch {
            RecordingService.statusFlow.collect { value ->
                _state.update { it.copy(recording = value) }
                if (!value.active && value.sessionId != null) refresh()
            }
        }
        viewModelScope.launch {
            player.state.collect { value -> _state.update { it.copy(playback = value) } }
        }
        viewModelScope.launch { AutomaticNotes.progress.collect { value -> _state.update { it.copy(automaticWork = value) } } }
        viewModelScope.launch {
            SpeechSetup.state.collect { value ->
                val finished = _state.value.speechSetup.running && !value.running
                _state.update { it.copy(speechSetup = value) }
                if (finished) refreshModel()
            }
        }
        viewModelScope.launch(Dispatchers.IO) { refreshChatGpt() }
        viewModelScope.launch(Dispatchers.IO) {
            val modelStatus = runCatching { models.status() }.getOrElse {
                ModelManager.Status(false, "The imported model could not be verified")
            }
            _state.update { it.copy(modelStatus = modelStatus) }
            refresh()
        }
    }

    fun query(value: String) = _state.update { it.copy(query = value) }
    fun select(id: String?) = _state.update { it.copy(selectedId = id) }
    fun dismissMessages() = _state.update { it.copy(error = null, notice = null) }
    // Astra via OpenAI ChatGPT: consent must be fresh and used only once.
    fun requestConsent() {
        recordingConsentGate.begin()
        _state.update { it.copy(showConsent = true) }
    }
    fun cancelConsent() {
        recordingConsentGate.clear()
        _state.update { it.copy(showConsent = false) }
    }
    fun consentApproved(basis: ConsentBasis): Boolean {
        val approved = recordingConsentGate.confirm()
        if (approved) confirmedBasis = basis
        _state.update { it.copy(showConsent = false) }
        return approved
    }
    fun microphonePermissionFinished(granted: Boolean) {
        cancelConsent()
        if (granted) _state.update { it.copy(notice = "Microphone permission is ready. Choose Record with consent again to start.") }
        else permissionDenied("Microphone")
    }
    fun prepareImport(source: String) = _state.update { it.copy(pendingImportSource = source) }
    fun prepareContact(id: String) = _state.update { it.copy(pendingContactId = id) }
    fun prepareModel(role: ModelManager.ModelFile) = _state.update { it.copy(pendingModelRole = role) }
    fun prepareExport(id: String, format: String) = _state.update { it.copy(pendingExport = id to format) }
    fun permissionDenied(permission: String) = _state.update { it.copy(error = "$permission permission was not granted; the requested action was not started") }

    fun documentPickerUnavailable() = _state.update {
        it.copy(error = "Android could not open the file picker. No file was opened or saved.", notice = null)
    }

    fun filteredItems(): List<ArchiveEnvelope> = CallPolicy.search(_state.value.items, _state.value.query)

    fun importAudio(uri: Uri, source: String) = operation("Importing encrypted recording") {
        val result = archive.importAudio(uri, source)
        AutomaticNotes.afterSaved(app, result)
        _state.update { it.copy(selectedId = result.record.id, notice = "Recording imported; integrity verification and consent remain separately reported") }
    }

    fun importText(text: String) = operation("Importing transcript") {
        val result = archive.importTranscript(text)
        AutomaticNotes.afterSaved(app, result)
        _state.update { it.copy(selectedId = result.record.id, notice = "Transcript imported locally") }
    }

    fun importModel(role: ModelManager.ModelFile, uri: Uri) = operation("Verifying model file") {
        val result = models.import(role, uri, getApplication())
        _state.update { it.copy(modelStatus = result, notice = result.message) }
    }

    fun startRecordingAfterPermission() {
        if (!recordingConsentGate.consume()) {
            _state.update { it.copy(showConsent = false, error = "Recording was not started. Confirm recording consent again.") }
            return
        }
        _state.update { it.copy(showConsent = false) }
        runCatching {
            val context = getApplication<Application>()
            context.startForegroundService(RecordingService.startIntent(context, confirmedBasis))
        }.onFailure { _state.update { it.copy(error = "Android could not start the visible recording service") } }
    }

    fun stopRecording() {
        val context = getApplication<Application>()
        context.startService(Intent(context, RecordingService::class.java).setAction(RecordingService.ACTION_STOP))
    }

    fun transcribe(id: String) = operation("Transcribing locally in 30-second windows") {
        val result = transcription.transcribe(id, _state.value.language)
        if (result.state == "transcribed") AutomaticNotes.askChatGpt(app, result.envelope)
        val message = if (result.state == "no_speech_detected") {
            "No speech text was returned across ${result.windows} decoded windows"
        } else {
            "Local transcription completed across ${result.windows} windows"
        }
        _state.update { it.copy(notice = message) }
        refresh()
    }

    fun saveTranscript(id: String, text: String) = operation("Saving transcript revision") {
        transcription.editTranscript(id, text)
        _state.update { it.copy(notice = "A new transcript revision was saved; the prior revision was retained") }
    }

    fun updateDetails(id: String, title: String, tags: String, notes: String) = operation("Saving record details") {
        val original = requireNotNull(archive.get(id))
        archive.save(
            original.copy(
                record = original.record.copy(
                    title = title.trim().take(200).ifEmpty { null },
                    tags = tags.split(',', '\n').map(String::trim).filter(String::isNotEmpty).distinct().take(30),
                    notes = notes.take(100_000).ifBlank { null },
                ),
            ),
        )
        _state.update { it.copy(notice = "Record details saved") }
    }

    fun setContact(id: String, uri: Uri) = operation("Linking selected contact") {
        val identity = ContactPicker.resolve(getApplication(), uri)
        val original = requireNotNull(archive.get(id))
        archive.save(original.copy(native = original.native.copy(contactName = identity.name, contactLookupKey = identity.lookupKey)))
    }

    fun removeContact(id: String) = operation("Removing contact link") {
        val original = requireNotNull(archive.get(id))
        archive.save(original.copy(native = original.native.copy(contactName = null, contactLookupKey = null)))
    }

    fun setRecordRetention(id: String, days: Int?) = operation("Updating retention") {
        require(days == null || days in listOf(0, 30, 90, 365))
        val original = requireNotNull(archive.get(id))
        archive.save(original.copy(native = original.native.copy(retentionDays = days)))
    }

    fun setLanguage(language: String) {
        if (language !in listOf("en", "zh", "ja", "yue")) return
        preferences.edit().putString("language", language).apply()
        _state.update { it.copy(language = language) }
    }

    fun setRetention(days: Int) {
        require(days in listOf(0, 30, 90, 365))
        preferences.edit().putInt("retentionDays", days).apply()
        _state.update { it.copy(retentionDays = days) }
    }

    fun setNotifications(enabled: Boolean) {
        preferences.edit().putBoolean("notifications", enabled).apply()
        _state.update { it.copy(notifications = enabled) }
    }

    fun setDetailedRecordingNotice(enabled: Boolean) {
        preferences.edit().putBoolean(RecordingNotice.PREFERENCE, enabled).apply()
        _state.update { it.copy(detailedRecordingNotice = enabled) }
    }

    fun notificationSettingsUnavailable() {
        _state.update { it.copy(error = "Android could not open its notification settings. Open them from the phone's own Settings app.") }
    }

    fun setPhoneDetection(enabled: Boolean) = operation("Updating phone-call detection") {
        if (enabled && androidx.core.content.ContextCompat.checkSelfPermission(
                getApplication(),
                android.Manifest.permission.READ_PHONE_STATE,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            throw IllegalStateException("Phone-state permission is required; detection was not enabled")
        }
        val activeId = preferences.getString(com.purpleindustries.aicallnotes.detection.PhoneCallDetectionReceiver.ACTIVE_CALL_ID, null)
        if (!enabled && activeId != null) archive.updateDetectedPhoneCall(activeId, "ended")
        preferences.edit()
            .putBoolean(com.purpleindustries.aicallnotes.detection.PhoneCallDetectionReceiver.PHONE_DETECTION_ENABLED, enabled)
            .remove(com.purpleindustries.aicallnotes.detection.PhoneCallDetectionReceiver.PHONE_DETECTION_ERROR)
            .apply {
                if (!enabled) remove(com.purpleindustries.aicallnotes.detection.PhoneCallDetectionReceiver.ACTIVE_CALL_ID)
            }
            .apply()
        _state.update {
            it.copy(
                phoneDetection = enabled,
                phoneDetectionError = null,
                notice = if (enabled) {
                    "Cellular call-state detection is on. It creates not-recorded events only and never starts the microphone."
                } else {
                    "Phone-call detection is off. Existing not-recorded events were preserved."
                },
            )
        }
    }

    fun refreshPhoneDetection() {
        _state.update {
            it.copy(
                phoneDetection = preferences.getBoolean(com.purpleindustries.aicallnotes.detection.PhoneCallDetectionReceiver.PHONE_DETECTION_ENABLED, false),
                phoneDetectionError = preferences.getString(com.purpleindustries.aicallnotes.detection.PhoneCallDetectionReceiver.PHONE_DETECTION_ERROR, null),
            )
        }
    }

    fun applyRetention() = operation("Applying retention policy") {
        val now = java.time.Instant.now()
        val expired = archive.list().filter { CallPolicy.retentionExpired(it, now, _state.value.retentionDays) }
        expired.forEach { archive.delete(it.record.id) }
        _state.update { it.copy(selectedId = null, notice = "Deleted ${expired.size} expired local records; cloud copies were not deleted") }
    }

    fun delete(id: String) = operation("Deleting local record") {
        player.stop()
        archive.delete(id)
        _state.update { it.copy(selectedId = null, notice = "Local record deleted; any cloud copy must be purged separately") }
    }

    fun play(id: String, position: Int = 0) = operation("Preparing protected playback") { player.play(id, position) }
    fun pause() = player.pause()
    fun resume() = player.resume()
    fun seek(milliseconds: Int) = player.seek(milliseconds)

    fun export(id: String, uri: Uri, format: String) = operation("Exporting selected record") {
        when (format) {
            "audio" -> archive.exportAudio(id, uri)
            "json" -> archive.exportMetadata(id, uri)
            else -> archive.exportTranscript(id, uri, format)
        }
        _state.update { it.copy(notice = "Verified export completed to the selected destination") }
    }

    fun driveAuthorizationIntent(): Intent? = runCatching { app.driveAuth.authorizationIntent() }.getOrElse {
        _state.update { state -> state.copy(error = it.message ?: "Google Drive is not configured") }
        null
    }

    fun handleDriveRedirect(intent: Intent) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, busyLabel = "Completing Google authorization") }
        app.driveAuth.handleRedirect(intent) { success, message ->
            _state.update {
                it.copy(
                    busy = false,
                    busyLabel = "",
                    driveConnected = success,
                    notice = if (success) message else null,
                    error = if (success) null else message,
                )
            }
        }
    }

    fun backupDrive() {
        if (!app.driveAuth.isConnected()) {
            _state.update { it.copy(error = "Connect Google Drive before starting a backup") }
            return
        }
        DriveSyncWorker.enqueue(getApplication())
        _state.update { it.copy(notice = "Encrypted backup queued. It is not verified until the worker finishes and each record shows drive_verified.") }
    }

    fun restoreDrive() = operation("Restoring encrypted Drive records") {
        val count = app.driveSync.restoreAll()
        _state.update { it.copy(notice = "Processed $count Drive metadata records; conflicts were preserved as copies") }
        refresh()
    }

    fun disconnectDrive() {
        app.driveAuth.disconnect()
        _state.update { it.copy(driveConnected = false, notice = "Local Drive connection removed. Existing cloud objects were not deleted; revoke access in the Google account when required.") }
    }

    fun exportRecoveryKey(destination: Uri, passphrase: CharArray) = operation("Exporting recovery key") {
        app.recoveryKeys.export(destination, passphrase)
        _state.update { it.copy(notice = "Recovery key exported. Store it separately; losing it makes Drive recovery impossible") }
    }

    fun importRecoveryKey(source: Uri, passphrase: CharArray) = operation("Importing recovery key") {
        app.recoveryKeys.import(source, passphrase)
        _state.update { it.copy(notice = "Recovery key imported; existing local records were not changed") }
    }

    fun setConsentGranted(id: String) = operation("Recording consent confirmation") {
        val original = requireNotNull(archive.get(id))
        archive.save(original.copy(record = original.record.copy(consent = original.record.consent.copy(status = "granted", noticeMode = "manual_confirmation"))))
        _state.update { it.copy(notice = "Consent confirmation saved as a manual user assertion") }
    }

    fun getSpeech() = SpeechSetup.start(app)

    private suspend fun refreshModel() {
        val status = withContext(Dispatchers.IO) { models.status() }
        _state.update { it.copy(modelStatus = status, notice = if (status.ready) status.message else it.notice) }
    }

    fun setAutomaticTranscript(enabled: Boolean) {
        preferences.edit().putBoolean(AutomaticNotes.TRANSCRIBE, enabled).apply()
        _state.update { it.copy(automaticTranscript = enabled) }
    }

    fun setAutomaticChatGpt(enabled: Boolean) {
        preferences.edit().putBoolean(AutomaticNotes.CHATGPT, enabled).apply()
        _state.update { it.copy(automaticChatGpt = enabled) }
    }

    private fun refreshChatGpt() {
        val account = app.chatGpt.account()
        _state.update { it.copy(chatGptConnected = account != null, chatGptEmail = account?.email) }
    }

    /** The sign in can take minutes, so the rest of the app stays usable. */
    fun connectChatGpt(openBrowser: (String) -> Unit, returnToApp: () -> Unit) {
        if (_state.value.chatGptConnecting) return
        _state.update { it.copy(chatGptConnecting = true, error = null, notice = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { app.chatGpt.connect(openBrowser) } }
            withContext(Dispatchers.IO) { refreshChatGpt() }
            val first = result.isSuccess && !preferences.getBoolean(CHATGPT_WELCOMED, false)
            if (first) preferences.edit().putBoolean(CHATGPT_WELCOMED, true).apply()
            _state.update {
                it.copy(
                    chatGptConnecting = false,
                    chatGptWelcome = first,
                    notice = if (result.isSuccess) "ChatGPT is connected" else null,
                    error = result.exceptionOrNull()?.let { error -> error.message?.take(300) ?: "ChatGPT could not be connected" },
                )
            }
            if (result.isSuccess) returnToApp()
        }
    }

    fun cancelChatGpt() = app.chatGpt.cancel()
    fun chatGptWelcomeSeen() = _state.update { it.copy(chatGptWelcome = false) }

    fun disconnectChatGpt() = operation("Disconnecting ChatGPT") {
        val confirmed = app.chatGpt.disconnect()
        refreshChatGpt()
        _state.update {
            it.copy(notice = if (confirmed) "ChatGPT is disconnected" else "ChatGPT is removed from this phone. OpenAI did not confirm it, so also remove AI Call Notes in the ChatGPT settings")
        }
    }

    fun writeNotes(id: String) = operation("ChatGPT is writing the notes") {
        try {
            val notes = app.chatGptNotes.write(AutomaticNotes.transcriptText(requireNotNull(archive.get(id))))
            archive.update(id) { AutomaticNotes.withNotes(it, notes) }
            _state.update { it.copy(notice = "The notes are ready") }
        } finally {
            refreshChatGpt()
        }
    }

    fun shareUnavailable(message: String) = _state.update { it.copy(error = message) }

    private fun operation(label: String, block: suspend () -> Unit) {
        if (_state.value.busy) {
            _state.update { it.copy(error = "Another archive operation is still running") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, busyLabel = label, error = null, notice = null) }
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (error: Exception) {
                _state.update { it.copy(error = error.message?.take(300) ?: "The operation failed") }
            } finally {
                _state.update { it.copy(busy = false, busyLabel = "") }
            }
        }
    }

    private suspend fun refresh() = withContext(Dispatchers.IO) {
        runCatching { archive.list() }.onSuccess { items ->
            _state.update { state ->
                state.copy(items = items, selectedId = state.selectedId?.takeIf { id -> items.any { it.record.id == id } })
            }
        }.onFailure {
            _state.update { it.copy(error = "The encrypted archive could not be read; existing files were preserved") }
        }
    }

    override fun onCleared() {
        app.chatGpt.cancel()
        player.close()
        super.onCleared()
    }

    private companion object {
        const val CHATGPT_WELCOMED = "chatGptWelcomed"
    }
}
