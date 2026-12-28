package com.purpleindustries.aicallnotes.transcription

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * The speech model for the one button setup: OpenAI Whisper base, made smaller by the sherpa-onnx project.
 * The revision and the hashes are fixed, so a changed file is refused.
 */
object SpeechModelDownload {
    data class Part(val role: ModelManager.ModelFile, val name: String, val bytes: Long, val sha256: String)

    const val SOURCE = "csukuangfj/sherpa-onnx-whisper-base@bb53ee204431c90d314c1cc08d28d23e5b7927cc"
    private const val BASE = "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-base/resolve/bb53ee204431c90d314c1cc08d28d23e5b7927cc"
    private const val MAX_REDIRECTS = 5

    val parts = listOf(
        Part(ModelManager.ModelFile.ENCODER, "base-encoder.int8.onnx", 29_120_534, "0b8fb1304b6109976038efff5ace81720e00386f3ff6b54ee8c75291ca0a1e11"),
        Part(ModelManager.ModelFile.DECODER, "base-decoder.int8.onnx", 130_672_026, "9759d217388a01b3a4c7c15533201067b48ae819c4daafc8624e64b9409dc02d"),
        Part(ModelManager.ModelFile.TOKENS, "base-tokens.txt", 816_730, "b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126"),
    )
    val totalBytes = parts.sumOf(Part::bytes)

    /** Continues a stopped download. Returns the checked files. */
    fun fetch(directory: File, base: String = BASE, wanted: List<Part> = parts, progress: (Long) -> Unit): Map<ModelManager.ModelFile, File> {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("There is no place for the speech files")
        val missing = wanted.sumOf { it.bytes - File(directory, "${it.role.fileName}.download").length() }
        if (directory.usableSpace in 1 until missing) throw IOException("The phone needs ${missing / 1_000_000} MB of free storage for speech to text")
        var done = 0L
        return wanted.associate { part ->
            val file = File(directory, "${part.role.fileName}.download")
            if (file.length() > part.bytes) file.delete()
            if (file.length() < part.bytes) load("$base/${part.name}", file, part) { progress(done + it) }
            if (sha256(file) != part.sha256) {
                file.delete()
                throw IOException("A speech file was damaged on the way. Tap the button again")
            }
            done += part.bytes
            progress(done)
            part.role to file
        }
    }

    private fun load(address: String, file: File, part: Part, progress: (Long) -> Unit) {
        val connection = open(address, file.length())
        try {
            val resumed = connection.responseCode == HttpURLConnection.HTTP_PARTIAL
            if (!resumed && connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("The speech files are not available now (HTTP ${connection.responseCode})")
            var size = if (resumed) file.length() else 0L
            connection.inputStream.use { input ->
                FileOutputStream(file, resumed).use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        size += read
                        if (size > part.bytes) throw IOException("A speech file is larger than expected")
                        output.write(buffer, 0, read)
                        progress(size)
                    }
                    output.fd.sync()
                }
            }
            if (size != part.bytes) throw IOException("The download stopped. Tap the button again to continue")
        } finally {
            connection.disconnect()
        }
    }

    private fun open(address: String, from: Long): HttpURLConnection {
        var url = URL(address)
        repeat(MAX_REDIRECTS) {
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = false
                setRequestProperty("Accept-Encoding", "identity")
                if (from > 0) setRequestProperty("Range", "bytes=$from-")
            }
            if (connection.responseCode !in 300..399) return connection
            val next = URL(url, connection.getHeaderField("Location") ?: throw IOException("The download address is invalid"))
            connection.disconnect()
            if (url.protocol == "https" && next.protocol != "https") throw IOException("The download address is not secure")
            url = next
        }
        throw IOException("The download address is invalid")
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
