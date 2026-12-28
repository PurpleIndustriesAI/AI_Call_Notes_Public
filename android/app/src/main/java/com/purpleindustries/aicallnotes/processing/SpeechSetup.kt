package com.purpleindustries.aicallnotes.processing

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.purpleindustries.aicallnotes.CallNotesApplication
import com.purpleindustries.aicallnotes.transcription.SpeechModelDownload
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The one button that makes speech to text ready. It goes on after a lost connection or a closed app. */
class SpeechSetup(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    data class State(val running: Boolean = false, val percent: Int = 0, val error: String? = null)

    override suspend fun doWork(): Result {
        val app = applicationContext as CallNotesApplication
        if (app.models.status().ready) return finish(app)
        return try {
            app.models.download { done ->
                if (isStopped) throw CancellationException("Stopped")
                _state.value = State(true, (done * 100 / SpeechModelDownload.totalBytes).toInt())
            }
            finish(app)
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (error: IOException) {
            if (runAttemptCount < MAX_RETRIES) {
                Result.retry()
            } else {
                _state.value = State(error = error.message ?: "The speech files could not be loaded")
                Result.failure()
            }
        }
    }

    /** Recordings that were made before the setup get their transcript now. */
    private fun finish(app: CallNotesApplication): Result {
        _state.value = State()
        ResultNotice.show(app, "Speech to text is ready")
        app.archive.list().filter(AutomaticNotes::needsTranscript).forEach { AutomaticNotes.afterSaved(app, it) }
        return Result.success()
    }

    companion object {
        private const val MAX_RETRIES = 5
        private const val WORK_NAME = "speech-setup"
        private val _state = MutableStateFlow(State())
        val state = _state.asStateFlow()

        fun start(context: Context) {
            _state.value = State(running = true)
            val request = OneTimeWorkRequestBuilder<SpeechSetup>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
