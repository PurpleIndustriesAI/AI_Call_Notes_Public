package com.purpleindustries.aicallnotes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.purpleindustries.aicallnotes.ArchiveViewModel
import com.purpleindustries.aicallnotes.core.ArchiveEnvelope
import com.purpleindustries.aicallnotes.transcription.ModelManager
import com.purpleindustries.aicallnotes.transcription.SpeechModelDownload

/** What the setup, ChatGPT and Claude parts of the screens can do. */
data class AiActions(
    val getSpeech: () -> Unit,
    val importModel: (ModelManager.ModelFile) -> Unit,
    val automaticTranscript: (Boolean) -> Unit,
    val connectChatGpt: () -> Unit,
    val cancelChatGpt: () -> Unit,
    val disconnectChatGpt: () -> Unit,
    val automaticChatGpt: (Boolean) -> Unit,
    val manageUsage: () -> Unit,
    val writeNotes: (String) -> Unit,
    val askClaude: (String) -> Unit,
    val shareNotes: (String) -> Unit,
)

private val downloadSize = "${SpeechModelDownload.totalBytes / 1_000_000} MB"

/** The only setup there is. It leaves the first screen when it is done. */
@Composable
fun SetupCard(state: ArchiveViewModel.UiState, ai: AiActions) {
    if (state.modelStatus.ready) return
    Card(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Set up once", style = MaterialTheme.typography.titleMedium)
            Text("Get speech to text, so your recordings become text on this phone. You can record before it is ready.")
            SpeechButton(state, ai)
        }
    }
}

@Composable
private fun SpeechButton(state: ArchiveViewModel.UiState, ai: AiActions) {
    if (state.speechSetup.running) {
        LinearProgressIndicator(progress = { state.speechSetup.percent / 100f }, modifier = Modifier.fillMaxWidth())
        val step = if (state.speechSetup.percent == 0) "Waiting for the internet" else "Getting speech to text: ${state.speechSetup.percent} percent"
        Text("$step. You can leave this screen.", style = MaterialTheme.typography.bodySmall)
    } else {
        Button(onClick = ai.getSpeech) { Text("Get speech to text") }
        Text("Downloads $downloadSize once from Hugging Face. Use Wi-Fi if your mobile data is limited.", style = MaterialTheme.typography.bodySmall)
    }
    state.speechSetup.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
fun SpeechSettings(state: ArchiveViewModel.UiState, ai: AiActions) {
    var ownFiles by rememberSaveable { mutableStateOf(false) }
    Text("Speech to text on this phone", style = MaterialTheme.typography.titleMedium)
    if (state.modelStatus.ready) Text(state.modelStatus.message) else SpeechButton(state, ai)
    Choice("Write transcripts automatically", state.automaticTranscript, ai.automaticTranscript)
    TextButton(onClick = { ownFiles = !ownFiles }) { Text(if (ownFiles) "Hide own model files" else "Use my own model files") }
    if (ownFiles) {
        ModelManager.ModelFile.entries.forEach { role ->
            OutlinedButton(onClick = { ai.importModel(role) }, enabled = !state.busy) { Text("Import ${role.fileName}") }
        }
    }
}

@Composable
fun ChatGptSettings(state: ArchiveViewModel.UiState, ai: AiActions) {
    Text("Notes by ChatGPT", style = MaterialTheme.typography.titleMedium)
    if (state.chatGptConnected) {
        Text("Using ChatGPT plan" + (state.chatGptEmail?.let { " of $it" } ?: ""))
        Choice("Write notes automatically", state.automaticChatGpt, ai.automaticChatGpt)
        Text("On: the text of each new transcript goes to ChatGPT. Off: only when you tap Write notes. The sound never leaves the phone this way.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = ai.manageUsage) { Text("Manage usage") }
            TextButton(onClick = ai.disconnectChatGpt) { Text("Disconnect ChatGPT") }
        }
    } else {
        Text("Use your ChatGPT Plus or Pro plan to write a title, a summary and a to do list for each transcript. The text of new transcripts then goes to OpenAI. You can turn that off here at any time.")
        if (state.chatGptConnecting) {
            Text("Finish the sign in in your browser. The app waits for 10 minutes.")
            OutlinedButton(onClick = ai.cancelChatGpt) { Text("Stop the sign in") }
        } else {
            Button(onClick = ai.connectChatGpt) { Text("Continue with ChatGPT") }
        }
    }
}

@Composable
fun NotesSection(envelope: ArchiveEnvelope, state: ArchiveViewModel.UiState, ai: AiActions, onSettings: () -> Unit) {
    val id = envelope.record.id
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Notes by AI", style = MaterialTheme.typography.titleMedium)
        if (envelope.native.summary.isNotBlank()) {
            Text(envelope.native.summary)
            OutlinedButton(onClick = { ai.shareNotes(id) }) { Text("Share notes") }
        }
        if (envelope.segments.isEmpty()) {
            Text("The notes need a transcript first.", style = MaterialTheme.typography.bodySmall)
            return
        }
        if (state.chatGptConnected) {
            Button(onClick = { ai.writeNotes(id) }, enabled = !state.busy) {
                Text(if (envelope.native.summary.isBlank()) "Write notes with ChatGPT" else "Write notes again")
            }
        } else {
            OutlinedButton(onClick = onSettings) { Text("Connect ChatGPT in Settings") }
        }
        OutlinedButton(onClick = { ai.askClaude(id) }) { Text("Send to Claude") }
        Text("Send to Claude opens your Claude app with the transcript. You tap send there, and you can paste the answer into Notes.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun ChatGptWelcome(onManageUsage: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("You're using your ChatGPT plan") },
        text = { Text("New transcripts get their notes from ChatGPT by themselves. This counts toward your ChatGPT plan. You can set a limit in ChatGPT and turn the automatic notes off in Settings.") },
        confirmButton = { Button(onClick = onDismiss) { Text("Got it") } },
        dismissButton = { TextButton(onClick = onManageUsage) { Text("Manage usage") } },
    )
}

@Composable
private fun Choice(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.semantics { contentDescription = label })
    }
}
