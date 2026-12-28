package com.purpleindustries.aicallnotes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.purpleindustries.aicallnotes.ArchiveViewModel
import com.purpleindustries.aicallnotes.R
import com.purpleindustries.aicallnotes.core.ArchiveEnvelope
import com.purpleindustries.aicallnotes.core.CallPolicy
import com.purpleindustries.aicallnotes.core.ConsentBasis

private const val SETTINGS_TAB = 2
private const val WIDE_SCREEN_DP = 840

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallNotesApp(
    viewModel: ArchiveViewModel,
    onImport: () -> Unit,
    ai: AiActions,
    onExport: (String, String) -> Unit,
    onContact: () -> Unit,
    onNotificationsPermission: () -> Unit,
    onAndroidNotificationSettings: () -> Unit,
    onMicrophonePermission: () -> Unit,
    onPhoneStatePermission: () -> Unit,
    onDriveConnect: () -> Unit,
    onDriveDisconnect: () -> Unit,
    onDriveBackup: () -> Unit,
    onDriveRestore: () -> Unit,
    onRecoveryExport: (CharArray) -> Unit,
    onRecoveryImport: (CharArray) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    var showImportSource by rememberSaveable { mutableStateOf(false) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var consentId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = state.items.firstOrNull { it.record.id == state.selectedId }
    BackHandler(enabled = selected != null && tab == 0) { viewModel.select(null) }

    if (state.showConsent) {
        ConsentDialog(onCancel = viewModel::cancelConsent, onConfirm = { basis ->
            if (viewModel.consentApproved(basis)) onMicrophonePermission()
        })
    }
    if (state.chatGptWelcome) ChatGptWelcome(onManageUsage = { viewModel.chatGptWelcomeSeen(); ai.manageUsage() }, onDismiss = viewModel::chatGptWelcomeSeen)
    if (showImportSource) {
        ImportSourceDialog(
            onDismiss = { showImportSource = false },
            onChoose = { source ->
                viewModel.prepareImport(source)
                showImportSource = false
                onImport()
            },
        )
    }
    deleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text("Delete local record?") },
            text = { Text("This removes local audio, transcript, and metadata. Cloud copies are not deleted by this action.") },
            confirmButton = {
                Button(onClick = { viewModel.delete(id); deleteId = null }) { Text("Delete local record") }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Cancel") } },
        )
    }
    consentId?.let { id ->
        AlertDialog(
            onDismissRequest = { consentId = null },
            title = { Text("Confirm documented consent") },
            text = { Text("Only continue when all required participants were informed and consented as applicable. This records your manual assertion; it does not independently prove consent or alter an existing recording.") },
            confirmButton = { Button(onClick = { viewModel.setConsentGranted(id); consentId = null }) { Text("Confirm consent") } },
            dismissButton = { TextButton(onClick = { consentId = null }) { Text("Cancel") } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("AI Call Notes", fontWeight = FontWeight.SemiBold)
                        Text("Private, local-first archive", style = MaterialTheme.typography.labelMedium)
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                listOf("Library" to R.drawable.ic_library, "Sources" to R.drawable.ic_sources, "Settings" to R.drawable.ic_settings).forEachIndexed { index, (label, icon) ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = { Icon(painterResource(icon), contentDescription = null) },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(state.busyLabel, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
            }
            state.automaticWork?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(it, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
            }
            state.error?.let { MessageBanner(it, true, viewModel::dismissMessages) }
            state.notice?.let { MessageBanner(it, false, viewModel::dismissMessages) }
            when (tab) {
                0 -> LibraryScreen(
                    state = state,
                    ai = ai,
                    onSettings = { tab = SETTINGS_TAB },
                    onSearch = viewModel::query,
                    onSelect = viewModel::select,
                    onRecord = viewModel::requestConsent,
                    onStop = viewModel::stopRecording,
                    onImport = { showImportSource = true },
                    onPlay = viewModel::play,
                    onPause = viewModel::pause,
                    onResume = viewModel::resume,
                    onSeek = viewModel::seek,
                    onTranscribe = viewModel::transcribe,
                    onLanguage = viewModel::setLanguage,
                    onSaveTranscript = viewModel::saveTranscript,
                    onSaveDetails = viewModel::updateDetails,
                    onContact = {
                        if (selected != null) {
                            viewModel.prepareContact(selected.record.id)
                            onContact()
                        }
                    },
                    onRemoveContact = viewModel::removeContact,
                    onRetention = viewModel::setRecordRetention,
                    onConsent = { consentId = selected?.record?.id },
                    onExport = onExport,
                    onDelete = { deleteId = it },
                )
                1 -> SourcesScreen()
                else -> SettingsScreen(
                    state = state,
                    ai = ai,
                    onLanguage = viewModel::setLanguage,
                    onRetention = viewModel::setRetention,
                    onApplyRetention = viewModel::applyRetention,
                    onNotifications = { enabled ->
                        viewModel.setNotifications(enabled)
                        if (enabled) onNotificationsPermission()
                    },
                    onDetailedRecordingNotice = { enabled ->
                        viewModel.setDetailedRecordingNotice(enabled)
                        if (enabled) onNotificationsPermission()
                    },
                    onAndroidNotificationSettings = onAndroidNotificationSettings,
                    onPhoneDetection = { enabled ->
                        if (enabled) onPhoneStatePermission() else viewModel.setPhoneDetection(false)
                    },
                    onDriveConnect = onDriveConnect,
                    onDriveDisconnect = onDriveDisconnect,
                    onDriveBackup = onDriveBackup,
                    onDriveRestore = onDriveRestore,
                    onRecoveryExport = onRecoveryExport,
                    onRecoveryImport = onRecoveryImport,
                )
            }
        }
    }
}

@Composable
private fun LibraryScreen(
    state: ArchiveViewModel.UiState,
    ai: AiActions,
    onSettings: () -> Unit,
    onSearch: (String) -> Unit,
    onSelect: (String?) -> Unit,
    onRecord: () -> Unit,
    onStop: () -> Unit,
    onImport: () -> Unit,
    onPlay: (String, Int) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onSeek: (Int) -> Unit,
    onTranscribe: (String) -> Unit,
    onLanguage: (String) -> Unit,
    onSaveTranscript: (String, String) -> Unit,
    onSaveDetails: (String, String, String, String) -> Unit,
    onContact: () -> Unit,
    onRemoveContact: (String) -> Unit,
    onRetention: (String, Int?) -> Unit,
    onConsent: () -> Unit,
    onExport: (String, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val selected = state.items.firstOrNull { it.record.id == state.selectedId }
    Column(Modifier.fillMaxSize()) {
        // On a phone an open record gets the whole screen. A running recording always stays visible.
        val onlyRecord = selected != null && LocalConfiguration.current.screenWidthDp < WIDE_SCREEN_DP
        if (!onlyRecord || state.recording.active) RecordingBanner(state, onRecord, onStop, onImport)
        if (onlyRecord) {
            TextButton(onClick = { onSelect(null) }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("Back to all recordings") }
        } else {
            SetupCard(state, ai)
            OutlinedTextField(
                value = state.query,
                onValueChange = onSearch,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                label = { Text("Search titles, contacts, tags, notes and transcripts") },
                singleLine = true,
            )
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth >= WIDE_SCREEN_DP.dp) {
                Row(Modifier.fillMaxSize()) {
                    CallList(state, onSelect, Modifier.width(360.dp).fillMaxHeight())
                    VerticalDivider()
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        DetailPane(selected, state, ai, onSettings, onPlay, onPause, onResume, onSeek, onTranscribe, onLanguage, onSaveTranscript, onSaveDetails, onContact, onRemoveContact, onRetention, onConsent, onExport, onDelete)
                    }
                }
            } else if (selected == null) {
                CallList(state, onSelect, Modifier.fillMaxSize())
            } else {
                DetailPane(selected, state, ai, onSettings, onPlay, onPause, onResume, onSeek, onTranscribe, onLanguage, onSaveTranscript, onSaveDetails, onContact, onRemoveContact, onRetention, onConsent, onExport, onDelete)
            }
        }
    }
}

@Composable
private fun RecordingBanner(state: ArchiveViewModel.UiState, onRecord: () -> Unit, onStop: () -> Unit, onImport: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (state.recording.active) "Recording · ${state.recording.elapsedSeconds}s" else "Record a conversation", fontWeight = FontWeight.SemiBold)
            Text(state.recording.message)
            Text("Uses this phone's microphone. You choose the notifications in Settings. It cannot record phone, WhatsApp, Discord, Teams or Zoom calls.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.recording.active) Button(onClick = onStop) { Text("Stop recording") }
                else Button(onClick = onRecord, enabled = !state.busy) { Text("Record with consent") }
                OutlinedButton(onClick = onImport, enabled = !state.busy) { Text("Import audio") }
            }
        }
    }
}

@Composable
private fun CallList(state: ArchiveViewModel.UiState, onSelect: (String?) -> Unit, modifier: Modifier) {
    val items = state.items.filter { item ->
        com.purpleindustries.aicallnotes.core.CallPolicy.search(listOf(item), state.query).isNotEmpty()
    }
    if (items.isEmpty()) {
        Column(Modifier.padding(32.dp).then(modifier), verticalArrangement = Arrangement.Center) {
            Text(if (state.query.isBlank()) "Your archive is empty" else "No matching records", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text("Record a conversation, or share a recording or a text from another app to AI Call Notes.")
        }
        return
    }
    LazyColumn(modifier, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(items, key = { it.record.id }) { envelope ->
            Card(onClick = { onSelect(envelope.record.id) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(envelope.record.title ?: "Untitled recording", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    Text("${PlainWords.source(envelope.record.sourceApp)} · ${PlainWords.time(envelope.record.createdAt)}")
                    Text("${PlainWords.state(envelope.record.quality.state)} · ${envelope.native.category}", style = MaterialTheme.typography.labelMedium)
                    envelope.native.contactName?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
}

@Composable
private fun VerticalDivider() {
    Surface(Modifier.width(1.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.outlineVariant) {}
}

@Composable
private fun DetailPane(
    envelope: ArchiveEnvelope?,
    state: ArchiveViewModel.UiState,
    ai: AiActions,
    onSettings: () -> Unit,
    onPlay: (String, Int) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onSeek: (Int) -> Unit,
    onTranscribe: (String) -> Unit,
    onLanguage: (String) -> Unit,
    onSaveTranscript: (String, String) -> Unit,
    onSaveDetails: (String, String, String, String) -> Unit,
    onContact: () -> Unit,
    onRemoveContact: (String) -> Unit,
    onRetention: (String, Int?) -> Unit,
    onConsent: () -> Unit,
    onExport: (String, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    if (envelope == null) {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center) { Text("Select a record", style = MaterialTheme.typography.titleLarge) }
        return
    }
    val id = envelope.record.id
    var title by rememberSaveable(id, envelope.record.title) { mutableStateOf(envelope.record.title.orEmpty()) }
    var tags by rememberSaveable(id) { mutableStateOf(envelope.record.tags.joinToString(", ")) }
    var notes by rememberSaveable(id) { mutableStateOf(envelope.record.notes.orEmpty()) }
    var transcript by rememberSaveable(id, envelope.native.transcriptRevision) {
        mutableStateOf(envelope.segments.joinToString("\n") { it.text })
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(envelope.record.title ?: "Untitled recording", style = MaterialTheme.typography.headlineSmall)
            Text("${PlainWords.source(envelope.record.sourceApp)} · ${PlainWords.time(envelope.record.createdAt)}")
            Text(PlainWords.state(envelope.record.quality.state))
            envelope.record.quality.warnings.forEach { Text(PlainWords.warning(it), color = MaterialTheme.colorScheme.secondary) }
        }
        if (envelope.native.audioObject != null) {
            item {
                Text("Playback", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.playback.callId == id && state.playback.playing) Button(onClick = onPause) { Text("Pause") }
                    else if (state.playback.callId == id && state.playback.positionMs > 0) Button(onClick = onResume) { Text("Resume") }
                    else Button(onClick = { onPlay(id, 0) }) { Text("Play") }
                }
            }
        }
        item { NotesSection(envelope, state, ai, onSettings) }
        item {
            Text("Transcript", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("en" to "English", "zh" to "Mandarin", "yue" to "Cantonese", "ja" to "Japanese").forEach { (code, label) ->
                    FilterChip(selected = state.language == code, onClick = { onLanguage(code) }, label = { Text(label) })
                }
            }
            Button(onClick = { onTranscribe(id) }, enabled = state.modelStatus.ready && envelope.native.audioObject != null && !state.busy) {
                Text(if (envelope.segments.isEmpty()) "Transcribe locally" else "Re-transcribe locally")
            }
            if (!state.modelStatus.ready) Text("Get speech to text on the first screen or in Settings.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(value = transcript, onValueChange = { transcript = it }, modifier = Modifier.fillMaxWidth(), minLines = 5, label = { Text("Editable transcript") })
            Button(onClick = { onSaveTranscript(id, transcript) }, enabled = !state.busy) { Text("Save transcript revision") }
            envelope.segments.forEach { segment ->
                TextButton(onClick = { onSeek(segment.startMs.toInt()) }) { Text("${segment.startMs / 1000}s · ${segment.text}") }
            }
        }
        item {
            HorizontalDivider()
            Text("Details and search", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Title") })
            OutlinedTextField(tags, { tags = it }, Modifier.fillMaxWidth(), label = { Text("Tags separated by commas") })
            OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("Notes") }, minLines = 3)
            Button(onClick = { onSaveDetails(id, title, tags, notes) }) { Text("Save details") }
            Text("Category: ${envelope.native.category}")
            Text("Consent: ${PlainWords.consent(envelope.record.consent.status, envelope.record.consent.noticeMode)}")
            if (envelope.record.consent.status != "granted") {
                OutlinedButton(onClick = onConsent) { Text("Confirm documented consent") }
            }
            Text("Contact: ${envelope.native.contactName ?: "Not linked"}")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onContact) { Text("Choose contact") }
                if (envelope.native.contactName != null) TextButton(onClick = { onRemoveContact(id) }) { Text("Remove") }
            }
        }
        item {
            Text("Per-record retention", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                listOf(null to "Default", 0 to "Keep", 30 to "30 days", 90 to "90 days", 365 to "1 year").forEach { (days, label) ->
                    FilterChip(selected = envelope.native.retentionDays == days, onClick = { onRetention(id, days) }, label = { Text(label) }, modifier = Modifier.padding(end = 6.dp))
                }
            }
        }
        item {
            Text("Take a copy out", style = MaterialTheme.typography.titleMedium)
            Text("The copy is not encrypted. It goes only to the place you choose.")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (envelope.native.audioObject != null) OutlinedButton(onClick = { onExport(id, "audio") }) { Text("Audio") }
                OutlinedButton(onClick = { onExport(id, "json") }) { Text("JSON") }
                OutlinedButton(onClick = { onExport(id, "txt") }) { Text("TXT") }
                OutlinedButton(onClick = { onExport(id, "srt") }) { Text("SRT") }
                OutlinedButton(onClick = { onExport(id, "vtt") }) { Text("WebVTT") }
            }
            TextButton(onClick = { onDelete(id) }) { Text("Delete local record", color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun SourcesScreen() {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Where recordings come from", style = MaterialTheme.typography.headlineSmall) }
        item { Text("What the app can do by itself, and what you share with it.") }
        items(CallPolicy.sources) { source ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(source.source, style = MaterialTheme.typography.titleMedium)
                    Text("Notices a call: ${source.detection}")
                    Text("Audio: ${source.audio}")
                    Text(source.explanation, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    state: ArchiveViewModel.UiState,
    ai: AiActions,
    onLanguage: (String) -> Unit,
    onRetention: (Int) -> Unit,
    onApplyRetention: () -> Unit,
    onNotifications: (Boolean) -> Unit,
    onDetailedRecordingNotice: (Boolean) -> Unit,
    onAndroidNotificationSettings: () -> Unit,
    onPhoneDetection: (Boolean) -> Unit,
    onDriveConnect: () -> Unit,
    onDriveDisconnect: () -> Unit,
    onDriveBackup: () -> Unit,
    onDriveRestore: () -> Unit,
    onRecoveryExport: (CharArray) -> Unit,
    onRecoveryImport: (CharArray) -> Unit,
) {
    var recoveryAction by rememberSaveable { mutableStateOf<String?>(null) }
    recoveryAction?.let { action ->
        RecoveryDialog(action, onDismiss = { recoveryAction = null }, onConfirm = { passphrase ->
            recoveryAction = null
            if (action == "export") onRecoveryExport(passphrase) else onRecoveryImport(passphrase)
        })
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Privacy and local processing", style = MaterialTheme.typography.headlineSmall)
        Text("Everything stays on this phone until you connect ChatGPT, use a backup or share something.")
        HorizontalDivider()
        SpeechSettings(state, ai)
        HorizontalDivider()
        ChatGptSettings(state, ai)
        HorizontalDivider()
        Text("Google Drive encrypted backup", style = MaterialTheme.typography.titleMedium)
        Text(if (state.driveConnected) "Connected with minimum drive.file scope" else "Not connected")
        Text("Only consent-confirmed records are automatically eligible. Uploads are resumable and verified; local originals are never deleted after upload. Restore preserves conflicts. Cloud deletion is separate and not performed by this release candidate.", style = MaterialTheme.typography.bodySmall)
        if (!state.driveConfigured) Text("Google Drive backup is not set up in this version.", color = MaterialTheme.colorScheme.error)
        if (state.driveConnected) {
            Button(onClick = onDriveBackup, enabled = !state.busy) { Text("Queue encrypted backup") }
            OutlinedButton(onClick = onDriveRestore, enabled = !state.busy) { Text("Restore and reconcile Drive records") }
            TextButton(onClick = onDriveDisconnect) { Text("Disconnect local Drive access") }
        } else {
            Button(onClick = onDriveConnect, enabled = state.driveConfigured && !state.busy) { Text("Connect Google Drive") }
        }
        OutlinedButton(onClick = { recoveryAction = "export" }, enabled = !state.busy) { Text("Export portable recovery key") }
        OutlinedButton(onClick = { recoveryAction = "import" }, enabled = !state.busy) { Text("Import recovery key on this device") }
        HorizontalDivider()
        Text("Default transcription language")
        listOf("en" to "English", "zh" to "Mandarin", "yue" to "Cantonese", "ja" to "Japanese").forEach { (code, label) ->
            FilterChip(selected = state.language == code, onClick = { onLanguage(code) }, label = { Text(label) })
        }
        HorizontalDivider()
        Text("Retention", style = MaterialTheme.typography.titleMedium)
        listOf(0 to "Keep until deleted", 30 to "30 days", 90 to "90 days", 365 to "1 year").forEach { (days, label) ->
            FilterChip(selected = state.retentionDays == days, onClick = { onRetention(days) }, label = { Text(label) })
        }
        OutlinedButton(onClick = onApplyRetention) { Text("Apply retention to local records now") }
        HorizontalDivider()
        Text("Notifications and indicators", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Result notifications", Modifier.weight(1f))
            Switch(checked = state.notifications, onCheckedChange = onNotifications,
                modifier = Modifier.semantics { contentDescription = "Result notifications" })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Detailed recording notification", Modifier.weight(1f))
            Switch(checked = state.detailedRecordingNotice, onCheckedChange = onDetailedRecordingNotice,
                modifier = Modifier.semantics { contentDescription = "Detailed recording notification" })
        }
        Text("On: a timer and a Stop button. Off: a silent notification with a Stop button, without a timer and not on the lock screen.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onAndroidNotificationSettings) { Text("Turn off all notifications in Android") }
        Text("Recording also works with all notifications off. Android shows its own microphone dot while any app records; no app can remove it.", style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Detect cellular calls (not recorded)", Modifier.weight(1f))
            Switch(checked = state.phoneDetection, onCheckedChange = onPhoneDetection, enabled = !state.busy,
                modifier = Modifier.semantics { contentDescription = "Detect cellular calls without recording" })
        }
        Text("Opt-in phone-state events create one searchable not-recorded entry per call. No phone number, call log, contact identity, or audio is collected. This never starts recording and does not detect WhatsApp, Discord, Teams, or Zoom.", style = MaterialTheme.typography.bodySmall)
        state.phoneDetectionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun RecoveryDialog(action: String, onDismiss: () -> Unit, onConfirm: (CharArray) -> Unit) {
    // Astra via OpenAI ChatGPT, exact model variant not reported. Never save recovery text in instance state.
    var passphrase by remember(action) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { passphrase = ""; onDismiss() },
        title = { Text(if (action == "export") "Export recovery key" else "Import recovery key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Use at least 12 characters. This protects only the portable key. Anyone with the exported key and cloud objects can decrypt them. A lost key cannot be recovered.")
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Recovery passphrase") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val copy = passphrase.toCharArray()
                passphrase = ""
                onConfirm(copy)
            }, enabled = passphrase.length >= 12) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = { passphrase = ""; onDismiss() }) { Text("Cancel") } },
    )
}

@Composable
private fun ConsentDialog(onCancel: () -> Unit, onConfirm: (ConsentBasis) -> Unit) {
    var basis by remember { mutableStateOf(ConsentBasis.DEFAULT) }
    var confirmed by remember { mutableStateOf(emptySet<String>()) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Confirm recording consent") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ConsentBasis.entries.forEach { choice ->
                        FilterChip(selected = basis == choice, onClick = { basis = choice; confirmed = emptySet() }, label = { Text(choice.label) })
                    }
                }
                basis.confirmations.forEach { label ->
                    val checked = label in confirmed
                    Row(Modifier.toggleable(checked, role = Role.Checkbox, onValueChange = {
                        confirmed = if (it) confirmed + label else confirmed - label
                    }), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked, null)
                        Text(label, Modifier.padding(start = 8.dp))
                    }
                }
                Text("In Nevada, an in person conversation needs the consent of one person in it. A phone call needs the consent of everybody on it. Other places can have stricter rules.")
            }
        },
        confirmButton = { Button(onClick = { onConfirm(basis) }, enabled = confirmed.containsAll(basis.confirmations)) { Text("Continue to microphone permission") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

@Composable
private fun ImportSourceDialog(onDismiss: () -> Unit, onChoose: (String) -> Unit) {
    val choices = listOf("phone_android" to "Phone / Samsung export", "whatsapp" to "WhatsApp export", "discord" to "Authorized Discord artifact", "teams" to "Authorized Teams artifact", "zoom" to "Authorized Zoom artifact", "other_import" to "Other lawful import")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Identify the recording source") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Imported consent remains unknown unless separately documented. An import is not represented as direct capture.")
                choices.forEach { (id, label) -> TextButton(onClick = { onChoose(id) }) { Text(label) } }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun MessageBanner(message: String, error: Boolean, dismiss: () -> Unit) {
    Surface(color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f))
            TextButton(onClick = dismiss) { Text("Dismiss") }
        }
    }
}
