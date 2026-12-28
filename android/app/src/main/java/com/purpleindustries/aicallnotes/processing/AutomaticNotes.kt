package com.purpleindustries.aicallnotes.processing

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.purpleindustries.aicallnotes.CallNotesApplication
import com.purpleindustries.aicallnotes.ai.CallNotesPrompt
import com.purpleindustries.aicallnotes.core.ArchiveEnvelope
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What happens by itself after a recording or a text is saved: transcript on the phone, then notes by ChatGPT if it is connected. */
object AutomaticNotes {
    const val TRANSCRIBE = "automaticTranscript"
    const val CHATGPT = "automaticChatGpt"
    const val DEFAULT = true
    internal const val ID = "id"
    private val UNTITLED = setOf("Microphone session", "Recovered microphone session", "Imported transcript")
    private val _progress = MutableStateFlow<String?>(null)
    val progress = _progress.asStateFlow()

    internal fun show(value: String?) { _progress.value = value }

    fun needsTranscript(envelope: ArchiveEnvelope) = envelope.native.audioObject != null && envelope.segments.isEmpty()

    fun transcriptText(envelope: ArchiveEnvelope) = envelope.segments.joinToString("\n") { it.text }.trim()

    /** The title of the person stays. Only a standard title is replaced. */
    fun withNotes(envelope: ArchiveEnvelope, notes: CallNotesPrompt.Notes): ArchiveEnvelope = envelope.copy(
        record = if (envelope.record.title in UNTITLED && notes.title.isNotBlank()) envelope.record.copy(title = notes.title) else envelope.record,
        native = envelope.native.copy(summary = notes.summary),
    )

    fun afterSaved(context: Context, envelope: ArchiveEnvelope) {
        if (needsTranscript(envelope)) {
            if (enabled(context, TRANSCRIBE)) enqueue<TranscriptWorker>(context, "transcript", envelope.record.id, NetworkType.NOT_REQUIRED)
        } else {
            askChatGpt(context, envelope)
        }
    }

    fun askChatGpt(context: Context, envelope: ArchiveEnvelope) {
        val app = context.applicationContext as CallNotesApplication
        if (transcriptText(envelope).isEmpty() || !enabled(context, CHATGPT) || app.chatGpt.account() == null) return
        enqueue<ChatGptWorker>(context, "notes", envelope.record.id, NetworkType.CONNECTED)
    }

    fun enabled(context: Context, name: String) =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean(name, DEFAULT)

    private inline fun <reified W : CoroutineWorker> enqueue(context: Context, kind: String, id: String, network: NetworkType) {
        val request = OneTimeWorkRequestBuilder<W>()
            .setInputData(workDataOf(ID to id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("$kind-$id", ExistingWorkPolicy.KEEP, request)
    }
}

/** Android stops a job after about 10 minutes and starts it again later. The transcript then goes on where it stopped. */
class TranscriptWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as CallNotesApplication
        val id = inputData.getString(AutomaticNotes.ID) ?: return Result.failure()
        val envelope = app.archive.get(id) ?: return Result.success()
        if (!AutomaticNotes.needsTranscript(envelope) || !app.models.status().ready) return Result.success()
        val language = applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("language", "en") ?: "en"
        AutomaticNotes.show("Writing the transcript on this phone")
        return try {
            val outcome = app.transcription.transcribe(id, language) { isStopped }
            AutomaticNotes.askChatGpt(applicationContext, outcome.envelope)
            Result.success()
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (_: Exception) {
            ResultNotice.show(applicationContext, "The transcript could not be written. Open the recording and try again")
            Result.failure()
        } finally {
            AutomaticNotes.show(null)
        }
    }
}

class ChatGptWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as CallNotesApplication
        val id = inputData.getString(AutomaticNotes.ID) ?: return Result.failure()
        val envelope = app.archive.get(id) ?: return Result.success()
        // The person can turn this off or sign out while the job waits.
        if (app.chatGpt.account() == null || !AutomaticNotes.enabled(applicationContext, AutomaticNotes.CHATGPT)) return Result.success()
        AutomaticNotes.show("ChatGPT is writing the notes")
        return try {
            val notes = app.chatGptNotes.write(AutomaticNotes.transcriptText(envelope))
            app.archive.update(id) { AutomaticNotes.withNotes(it, notes) }
            ResultNotice.show(applicationContext, "Your notes are ready")
            Result.success()
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (error: IOException) {
            if (runAttemptCount < MAX_RETRIES) Result.retry() else failed(error)
        } catch (error: Exception) {
            failed(error)
        } finally {
            AutomaticNotes.show(null)
        }
    }

    private fun failed(error: Exception): Result {
        ResultNotice.show(applicationContext, error.message ?: "ChatGPT could not write the notes")
        return Result.failure()
    }

    private companion object {
        const val MAX_RETRIES = 5
    }
}
