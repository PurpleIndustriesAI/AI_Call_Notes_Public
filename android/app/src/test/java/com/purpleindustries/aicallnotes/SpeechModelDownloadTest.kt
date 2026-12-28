package com.purpleindustries.aicallnotes

import com.purpleindustries.aicallnotes.transcription.ModelManager.ModelFile
import com.purpleindustries.aicallnotes.transcription.SpeechModelDownload
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SpeechModelDownloadTest {
    @get:Rule val folder = TemporaryFolder()
    private val content = ByteArray(300_000) { (it % 251).toByte() }
    private val hash = MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }
    private val part = SpeechModelDownload.Part(ModelFile.TOKENS, "tokens", content.size.toLong(), hash)

    private fun server(bytes: ByteArray = content) = TinyServer { request ->
        val from = request.headers["range"]?.removePrefix("bytes=")?.removeSuffix("-")?.toInt()
        when {
            request.target == "/start/tokens" -> TinyServer.Answer(302, ByteArray(0), mapOf("Location" to "/files/tokens"))
            from != null -> TinyServer.Answer(206, bytes.copyOfRange(from, bytes.size))
            else -> TinyServer.Answer(200, bytes)
        }
    }

    @Test fun aFileIsLoadedOverARedirectAndChecked() = server().use { server ->
        var last = 0L
        val file = SpeechModelDownload.fetch(folder.root, "${server.address}/start", listOf(part)) { last = it }.getValue(ModelFile.TOKENS)
        assertArrayEquals(content, file.readBytes())
        assertEquals(part.bytes, last)
    }

    @Test fun aStoppedDownloadGoesOn() = server().use { server ->
        File(folder.root, "tokens.txt.download").writeBytes(content.copyOf(100_000))
        val file = SpeechModelDownload.fetch(folder.root, "${server.address}/start", listOf(part)) {}.getValue(ModelFile.TOKENS)
        assertArrayEquals(content, file.readBytes())
        assertEquals("bytes=100000-", server.requests.last().headers["range"])
    }

    @Test fun aChangedFileIsRefusedAndRemoved() = server(content.copyOf().also { it[5] = 99 }).use { server ->
        assertThrows(IOException::class.java) { SpeechModelDownload.fetch(folder.root, "${server.address}/start", listOf(part)) {} }
        assertFalse(File(folder.root, "tokens.txt.download").exists())
    }
}
