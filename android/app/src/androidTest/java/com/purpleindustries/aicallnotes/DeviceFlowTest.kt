package com.purpleindustries.aicallnotes

import android.Manifest
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.purpleindustries.aicallnotes.media.WavFile
import com.purpleindustries.aicallnotes.media.WavStreamInspector
import com.purpleindustries.aicallnotes.recording.RecordingService
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Drives the installed app on a device: record, stop, read back, import, share, export, delete. */
@RunWith(AndroidJUnit4::class)
class DeviceFlowTest {
    @get:Rule(order = 0) val permissions: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
    @get:Rule(order = 1) val screen = createAndroidComposeRule<MainActivity>()

    private val app get() = screen.activity.application as CallNotesApplication
    private val archive get() = app.archive

    private lateinit var firstIntent: Intent

    @Before fun emptyArchive() {
        firstIntent = screen.activity.intent
        archive.list().forEach { archive.delete(it.record.id) }
    }

    /** The test tool finds the screen by its first intent, and a shared file replaces that one. */
    @After fun restoreIntent() {
        screen.activity.intent = firstIntent
    }

    private fun waitForText(text: String, seconds: Long = 20) =
        screen.waitUntil(seconds * 1_000) { screen.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun tone(seconds: Int): ByteArray {
        val pcm = ByteBuffer.allocate(seconds * 16_000 * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(seconds * 16_000) { pcm.putShort((sin(2 * PI * 440 * it / 16_000) * 8_000).toInt().toShort()) }
        return WavFile.header(pcm.capacity()) + pcm.array()
    }

    /** A shared sound file, the way a phone's own recorder offers one. */
    private fun sharedRecording(bytes: ByteArray, name: String): Uri {
        val resolver = app.contentResolver
        val uri = requireNotNull(resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/x-wav")
        }))
        resolver.openOutputStream(uri)!!.use { it.write(bytes) }
        return uri
    }

    @Test fun aRecordingNeedsConsentAndIsSavedAndReadBack() {
        screen.onNodeWithText("Record with consent").performClick()
        screen.onNodeWithText("Continue to microphone permission").assertIsNotEnabled()
        // In person is the default and asks only for the consent of the user.
        screen.onNodeWithText("I am in this conversation and I agree to record it").performClick()
        val started = SystemClock.elapsedRealtime()
        screen.onNodeWithText("Continue to microphone permission").performClick()
        waitForText("Stop recording")
        Thread.sleep(4_000)
        screen.onNodeWithText("Stop recording").performClick()
        waitForText("Recording verified and saved")
        val passed = SystemClock.elapsedRealtime() - started

        val saved = archive.list().single()
        assertEquals("VERIFIED", saved.record.quality.state)
        assertEquals("granted", saved.record.consent.status)
        assertEquals("one_party_in_person", saved.record.consent.noticeMode)
        assertTrue("${saved.native.durationMs} ms recorded in $passed ms", saved.native.durationMs!! in 2_500..passed)

        val exported = File(app.cacheDir, "export.wav")
        archive.exportAudio(saved.record.id, Uri.fromFile(exported))
        assertEquals(saved.native.durationMs, WavStreamInspector.inspect(exported.inputStream()).durationMs)
        exported.delete()
    }

    @Test fun aPhoneCallNeedsTheConsentOfEverybody() {
        val next = "Continue to microphone permission"
        screen.onNodeWithText("Record with consent").performClick()
        screen.onNodeWithText("I am in this conversation and I agree to record it").performClick()
        screen.onNodeWithText("Phone call on speaker").performClick()
        listOf("Everybody on the call knows about the recording", "Everybody on the call agreed", "This is not an emergency call").forEach {
            screen.onNodeWithText(next).assertIsNotEnabled()
            screen.onNodeWithText(it).performClick()
        }
        screen.onNodeWithText(next).performClick()
        waitForText("Stop recording")
        Thread.sleep(2_000)
        screen.onNodeWithText("Stop recording").performClick()
        waitForText("Recording verified and saved")
        assertEquals("all_parties_phone_call", archive.list().single().record.consent.noticeMode)
    }

    @Test fun storedFilesAreEncrypted() {
        val bytes = tone(2)
        val record = archive.importAudio(sharedRecording(bytes, "encrypted_${System.nanoTime()}.wav"), "other_import")
        val probe = bytes.copyOfRange(44, 44 + 64)
        val files = app.noBackupFilesDir.walkTopDown().filter { it.isFile && !it.path.contains("/models/") }.toList()
        assertTrue(files.isNotEmpty())
        files.forEach { file ->
            val stored = file.readBytes()
            assertFalse("${file.name} holds readable sound", stored.decodeToString().contains("RIFF") || contains(stored, probe))
            assertFalse("${file.name} holds a readable title", stored.decodeToString().contains("encrypted_"))
        }
        val exported = File(app.cacheDir, "back.wav")
        archive.exportAudio(record.record.id, Uri.fromFile(exported))
        assertTrue(bytes.contentEquals(exported.readBytes()))
        exported.delete()
    }

    private fun contains(all: ByteArray, part: ByteArray): Boolean =
        (0..all.size - part.size).any { start -> part.indices.all { all[start + it] == part[it] } }

    @Test fun aSharedRecordingOpensAndPlays() {
        val uri = sharedRecording(tone(3), "shared_${System.nanoTime()}.wav")
        screen.activity.startActivity(Intent(screen.activity, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("audio/x-wav")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
        screen.waitUntil(20_000) { archive.list().isNotEmpty() }
        waitForText("Playback")
        screen.onNodeWithText("Play").performClick()
        waitForText("Pause")
    }

    @Test fun sharedTextBecomesASearchableTranscript() {
        screen.activity.startActivity(Intent(screen.activity, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "Please send the invoice for the repair on Monday").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
        waitForText("Transcript imported locally")
        val saved = archive.list().single()
        assertEquals("finance", saved.native.category)
        val exported = File(app.cacheDir, "text.srt")
        archive.exportTranscript(saved.record.id, Uri.fromFile(exported), "srt")
        assertTrue(exported.readText().contains("invoice"))
        exported.delete()
        archive.delete(saved.record.id)
        assertTrue(archive.list().isEmpty())
    }

    private fun shownNotifications() = app.getSystemService(android.app.NotificationManager::class.java).activeNotifications

    /** By its number, because Android can add a summary of its own for the same channel. */
    private fun recordingNotification() = shownNotifications().firstOrNull { it.id == 41 }?.notification

    private fun waitForChannel(id: String) {
        val end = SystemClock.elapsedRealtime() + 15_000
        while (recordingNotification()?.channelId != id && SystemClock.elapsedRealtime() < end) Thread.sleep(100)
        assertEquals("Shown: ${shownNotifications().map { "${it.id} ${it.notification.channelId}" }}", id, recordingNotification()?.channelId)
    }

    @Test fun theOwnerChoosesTheRecordingNotificationAlsoDuringARecording() {
        val settings = app.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
        screen.onNodeWithText("Settings").performClick()
        screen.onNodeWithContentDescription("Detailed recording notification").performScrollTo().performClick()
        screen.waitUntil(5_000) { !settings.getBoolean("recordingNotice", true) }
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                app.startForegroundService(RecordingService.startIntent(app, com.purpleindustries.aicallnotes.core.ConsentBasis.DEFAULT))
            }
            waitForChannel("own-recording-quiet")
            val quiet = recordingNotification()!!
            assertEquals(android.app.Notification.VISIBILITY_SECRET, quiet.visibility)
            assertEquals("Stop", quiet.actions.single().title.toString())
            screen.onNodeWithContentDescription("Detailed recording notification").performClick()
            waitForChannel("own-recording")
        } finally {
            settings.edit().remove("recordingNotice").commit()
            app.startService(Intent(app, RecordingService::class.java).setAction(RecordingService.ACTION_STOP))
        }
        screen.waitUntil(20_000) { !RecordingService.status.value.active && archive.list().isNotEmpty() }
    }

    /** A refused start used to end the service before its notification, which stops the whole app. */
    @Test fun aStartWithoutConsentIsRefusedAndTheAppKeepsRunning() {
        RecordingService.status.value = RecordingService.RecordingStatus()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            app.startForegroundService(Intent(app, RecordingService::class.java).setAction(RecordingService.ACTION_START))
        }
        screen.waitUntil(10_000) { RecordingService.status.value.message.contains("was not started") }
        Thread.sleep(6_000)
        assertFalse(RecordingService.status.value.active)
        assertTrue(archive.list().isEmpty())
        screen.onNodeWithText("Record with consent").assertIsDisplayed()
    }

    /** Text typed into a recording without a transcript used to be lost without a word. */
    @Test fun aTranscriptCanBeTypedByHand() {
        val record = archive.importAudio(sharedRecording(tone(2), "typed_${System.nanoTime()}.wav"), "other_import")
        app.transcription.editTranscript(record.record.id, "We meet on Friday")
        assertEquals("We meet on Friday", archive.get(record.record.id)!!.segments.single().text)
    }

    @Test fun anUnfinishedTranscriptIsKeptEncryptedAndRemovedWithItsRecording() {
        val record = archive.importTranscript("Text")
        val id = record.record.id
        val part = com.purpleindustries.aicallnotes.core.TranscriptProgress("en", 3, record.segments)
        archive.saveProgress(id, part)
        assertEquals(part, archive.loadProgress(id))
        archive.delete(id)
        assertEquals(null, archive.loadProgress(id))
    }

    @Test fun theChatGptSignInIsKeptEncrypted() {
        val file = File(app.noBackupFilesDir, "ai/chatgpt.acn")
        val before = file.takeIf(File::isFile)?.readBytes()
        val vault = com.purpleindustries.aicallnotes.ai.ChatGptVault(app)
        val account = com.purpleindustries.aicallnotes.ai.ChatGptAccount("urn:uuid:test", "client", refreshToken = "secret-refresh-token")
        try {
            vault.save(account)
            assertEquals(account, vault.load())
            assertFalse(file.readBytes().decodeToString().contains("secret-refresh-token"))
        } finally {
            if (before == null) file.delete() else file.writeBytes(before)
        }
    }

    /**
     * The real path of a new person: one tap for the setup, share a recording, read the text.
     * Runs only with "-e speechFile PATH -e speechWord WORD", because it can load 160 MB.
     */
    @Test fun oneTapSetupThenARecordingBecomesText() {
        val arguments = InstrumentationRegistry.getArguments()
        val path = arguments.getString("speechFile")
        org.junit.Assume.assumeNotNull(path)
        val word = arguments.getString("speechWord").orEmpty()
        val uri = sharedRecording(File(path!!).readBytes(), "speech_${System.nanoTime()}.wav")
        if (!app.models.status().ready) screen.onNodeWithText("Get speech to text").performClick()
        screen.activity.startActivity(Intent(screen.activity, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("audio/x-wav")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
        screen.waitUntil(300_000) { archive.list().singleOrNull()?.segments?.isNotEmpty() == true }
        val text = archive.list().single().segments.joinToString(" ") { it.text }
        android.util.Log.i("AICallNotesTest", "Transcript: $text")
        assertTrue(text, text.contains(word, ignoreCase = true))
    }

    @Test fun theSetupAndChatGptAreOffered() {
        if (!app.models.status().ready) waitForText("Set up once")
        screen.onNodeWithText("Settings").performClick()
        waitForText("Notes by ChatGPT")
        if (app.chatGpt.account() == null) screen.onNodeWithText("Continue with ChatGPT").performScrollTo().assertIsDisplayed()
    }

    @Test fun everyTabOpens() {
        screen.onNodeWithText("Sources").performClick()
        waitForText("Where recordings come from")
        screen.onNodeWithText("Settings").performClick()
        waitForText("Speech to text on this phone")
        screen.onAllNodesWithText("Library").onFirst().performClick()
        waitForText("Record with consent")
        assertNotNull(screen.activity)
    }
}
