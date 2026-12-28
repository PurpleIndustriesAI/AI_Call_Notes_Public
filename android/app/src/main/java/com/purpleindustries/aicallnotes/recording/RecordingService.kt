package com.purpleindustries.aicallnotes.recording

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.purpleindustries.aicallnotes.CallNotesApplication
import com.purpleindustries.aicallnotes.MainActivity
import com.purpleindustries.aicallnotes.R
import com.purpleindustries.aicallnotes.core.CallPolicy
import com.purpleindustries.aicallnotes.core.Consent
import com.purpleindustries.aicallnotes.core.RecordingNotice
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Visible app-owned microphone sessions only; never a third-party or cellular call-capture path. */
class RecordingService : Service() {
    data class RecordingStatus(
        val active: Boolean = false,
        val sessionId: String? = null,
        val elapsedSeconds: Long = 0,
        val message: String = "Not recording",
    )

    private val executor = Executors.newSingleThreadExecutor()
    private val running = AtomicBoolean(false)
    @Volatile private var recorder: AudioRecord? = null
    @Volatile private var interrupted = false
    private var sessionId: String? = null
    private var audioFocus: AudioFocusRequest? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                // A deliberate user stop is a normal completion, not an interrupted recording.
                running.set(false)
                recorder?.stopSafely()
            }
            ACTION_START -> start(intent)
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun start(intent: Intent) {
        if (running.get()) return
        interrupted = false
        val openIntent = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this, 2, Intent(this, RecordingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Android stops the app if a service started in the foreground ends before it shows its notification.
        // So the notification comes first, also when the checks below refuse the recording.
        try {
            startForeground(
                NOTIFICATION_ID,
                notification("Starting the recording", openIntent, stopIntent),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } catch (_: Exception) {
            refuse("Android did not allow the foreground microphone service")
            return
        }
        val consentGranted = intent.getStringExtra(EXTRA_CONSENT) == CONSENT_TOKEN
        val emergency = intent.getBooleanExtra(EXTRA_EMERGENCY, false)
        val audioManager = getSystemService(AudioManager::class.java)
        if (!CallPolicy.canStartOwnRecording(Consent(if (consentGranted) "granted" else "unknown"), "app_owned", emergency) ||
            audioManager.mode != AudioManager.MODE_NORMAL ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            refuse("Recording was not started. It needs consent, the microphone permission, and no phone call in progress")
            return
        }
        val archive = (application as CallNotesApplication).archive
        val session = try {
            archive.startSession()
        } catch (_: Exception) {
            refuse("Recording could not create its protected recovery journal")
            return
        }
        sessionId = session.id
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setOnAudioFocusChangeListener { change ->
                if (change <= AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    interrupted = true
                    running.set(false)
                    recorder?.stopSafely()
                }
            }
            .build()
        if (audioManager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            finishWithError(session.id, "Recording was not started because audio focus is unavailable")
            return
        }
        audioFocus = focus
        running.set(true)
        status.value = RecordingStatus(true, session.id, 0, "Recording this phone's microphone")
        executor.execute { capture(session.id, openIntent, stopIntent) }
    }

    private fun capture(id: String, openIntent: PendingIntent, stopIntent: PendingIntent) {
        val archive = (application as CallNotesApplication).archive
        val minimum = AudioRecord.getMinBufferSize(SAMPLE_RATE, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT)
        if (minimum <= 0) {
            finishWithError(id, "This device has no supported mono microphone buffer")
            return
        }
        val bufferBytes = maxOf(minimum, SAMPLE_RATE / 5)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            finishWithError(id, "Recording was not started because the microphone permission is unavailable")
            return
        }
        val audio = try {
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.MIC)
                .setAudioFormat(
                    android.media.AudioFormat.Builder()
                        .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(android.media.AudioFormat.CHANNEL_IN_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(bufferBytes)
                .build()
        } catch (_: Exception) {
            finishWithError(id, "Unable to initialize the microphone")
            return
        }
        if (audio.state != AudioRecord.STATE_INITIALIZED) {
            audio.release()
            finishWithError(id, "The microphone is unavailable")
            return
        }
        recorder = audio
        val buffer = ByteArray(bufferBytes)
        val chunk = ByteArrayOutputStream(MAX_CHUNK_BYTES)
        var totalSamples = 0L
        var lastStatusSecond = -1L
        var shownNotice: RecordingNotice? = null
        val started = SystemClock.elapsedRealtime()
        try {
            audio.startRecording()
            while (running.get()) {
                val read = audio.read(buffer, 0, minOf(buffer.size, MAX_CHUNK_BYTES - chunk.size()))
                if (read < 0) throw RecordingException("Microphone read failed")
                if (read > 0) {
                    chunk.write(buffer, 0, read)
                    totalSamples += read / 2
                }
                val elapsed = (SystemClock.elapsedRealtime() - started) / 1000
                if (elapsed != lastStatusSecond) {
                    lastStatusSecond = elapsed
                    status.value = RecordingStatus(true, id, elapsed, "Recording this phone's microphone")
                    // Read each second, so a change in Settings also applies to a running recording.
                    val notice = chosenNotice()
                    if (notice.showsTimer || notice != shownNotice) {
                        val text = if (notice.showsTimer) "Recording · ${formatDuration(elapsed)}" else "Recording"
                        getSystemService(android.app.NotificationManager::class.java)
                            .notify(NOTIFICATION_ID, notification(text, openIntent, stopIntent, notice))
                        shownNotice = notice
                    }
                }
                if (getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL ||
                    filesDir.usableSpace < MIN_FREE_BYTES || totalSamples >= MAX_SAMPLES
                ) {
                    interrupted = true
                    running.set(false)
                }
                if (chunk.size() >= MAX_CHUNK_BYTES || !running.get()) flushChunk(id, chunk)
            }
        } catch (_: Exception) {
            interrupted = true
            status.value = RecordingStatus(true, id, message = "Recording interrupted; preserving captured audio")
        } finally {
            running.set(false)
            recorder = null
            try {
                if (audio.recordingState == AudioRecord.RECORDSTATE_RECORDING) audio.stop()
            } catch (_: Exception) {
                interrupted = true
            }
            audio.release()
            audioFocus?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
            audioFocus = null
            try {
                flushChunk(id, chunk)
                val result = archive.finalizeSession(id, interrupted)
                status.value = RecordingStatus(
                    active = false,
                    sessionId = id,
                    elapsedSeconds = result.native.durationMs?.div(1000) ?: 0,
                    message = if (interrupted) "Partial recording recovered" else "Recording verified and saved",
                )
            } catch (_: Exception) {
                status.value = RecordingStatus(false, id, message = "Recording needs recovery; its encrypted session journal was retained")
            }
            notifyResult(status.value.message)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun flushChunk(id: String, chunk: ByteArrayOutputStream) {
        if (chunk.size() == 0) return
        val bytes = chunk.toByteArray()
        try {
            (application as CallNotesApplication).archive.appendSessionChunk(id, bytes)
        } finally {
            chunk.reset()
            bytes.fill(0)
        }
    }

    private fun refuse(message: String) {
        status.value = RecordingStatus(message = message)
        notifyResult(message)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun finishWithError(id: String, message: String) {
        interrupted = true
        running.set(false)
        runCatching { (application as CallNotesApplication).archive.finalizeSession(id, interrupted = true) }
        status.value = RecordingStatus(false, id, message = message)
        notifyResult(message)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun chosenNotice(): RecordingNotice = RecordingNotice.of(
        getSharedPreferences("settings", MODE_PRIVATE).getBoolean(RecordingNotice.PREFERENCE, RecordingNotice.DEFAULT_DETAILED),
    )

    private fun notification(
        text: String,
        open: PendingIntent,
        stop: PendingIntent,
        notice: RecordingNotice = chosenNotice(),
    ): Notification =
        NotificationCompat.Builder(this, notice.channelId)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("AI Call Notes")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setSilent(notice == RecordingNotice.QUIET)
            .setVisibility(if (notice.showsOnLockScreen) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_SECRET)
            .addAction(0, "Stop", stop)
            .build()

    private fun notifyResult(text: String) {
        if (!getSharedPreferences("settings", MODE_PRIVATE).getBoolean("notifications", true)) return
        if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            this,
            3,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val result = NotificationCompat.Builder(this, CallNotesApplication.RESULTS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("AI Call Notes")
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        getSystemService(android.app.NotificationManager::class.java).notify(RESULT_NOTIFICATION_ID, result)
    }

    override fun onDestroy() {
        if (running.get()) {
            interrupted = true
            running.set(false)
            recorder?.stopSafely()
        }
        super.onDestroy()
    }

    private fun AudioRecord.stopSafely() {
        runCatching { if (recordingState == AudioRecord.RECORDSTATE_RECORDING) stop() }
    }

    companion object {
        const val ACTION_START = "com.purpleindustries.aicallnotes.action.START_OWN_RECORDING"
        const val ACTION_STOP = "com.purpleindustries.aicallnotes.action.STOP_OWN_RECORDING"
        const val EXTRA_CONSENT = "consent"
        const val EXTRA_EMERGENCY = "emergency"
        const val CONSENT_TOKEN = "all_participants_informed_and_consent_confirmed"
        private const val NOTIFICATION_ID = 41
        private const val RESULT_NOTIFICATION_ID = 42
        private const val SAMPLE_RATE = 16_000
        private const val MAX_CHUNK_BYTES = SAMPLE_RATE * 2 * 5
        private const val MAX_SAMPLES = SAMPLE_RATE.toLong() * 60 * 120
        private const val MIN_FREE_BYTES = 32L * 1024 * 1024
        val status = MutableStateFlow(RecordingStatus())
        val statusFlow = status.asStateFlow()

        fun startIntent(context: Context): Intent = Intent(context, RecordingService::class.java)
            .setAction(ACTION_START)
            .putExtra(EXTRA_CONSENT, CONSENT_TOKEN)

        private fun formatDuration(seconds: Long): String = "%02d:%02d".format(seconds / 60, seconds % 60)
    }

    private class RecordingException(message: String) : Exception(message)
}
