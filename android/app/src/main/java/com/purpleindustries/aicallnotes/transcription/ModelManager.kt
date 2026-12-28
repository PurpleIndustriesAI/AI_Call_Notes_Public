package com.purpleindustries.aicallnotes.transcription

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Models are non-customer assets. Their hashes and provenance are stored separately from encrypted call content. */
class ModelManager(context: Context) {
    private val directory = File(context.noBackupFilesDir, "models/whisper")
    private val manifestFile = File(directory, "manifest.json")
    private val json = Json { prettyPrint = true }

    @Serializable
    data class ModelManifest(
        val runtime: String = "sherpa-onnx-2.0.4",
        val encoderSha256: String,
        val decoderSha256: String,
        val tokensSha256: String,
        val source: String = "user_imported",
    )

    data class Status(
        val ready: Boolean,
        val message: String,
        val manifest: ModelManifest? = null,
    )

    fun status(): Status {
        val files = ModelFile.entries.map { file(it) }
        if (files.any { !it.isFile } || !manifestFile.isFile) {
            return Status(false, "Speech to text is not set up yet")
        }
        val manifest = runCatching { json.decodeFromString<ModelManifest>(manifestFile.readText()) }.getOrNull()
            ?: return Status(false, "The model manifest is invalid; import the model files again")
        val expected = listOf(manifest.encoderSha256, manifest.decoderSha256, manifest.tokensSha256)
        files.zip(expected).forEach { (file, hash) ->
            if (!file.sha256().equals(hash, ignoreCase = true)) return Status(false, "A model file failed its SHA-256 check")
        }
        return Status(true, "Speech to text is ready", manifest)
    }

    @Synchronized
    fun import(role: ModelFile, uri: Uri, context: Context): Status {
        val target = file(role)
        require(directory.isDirectory || directory.mkdirs()) { "Unable to create model storage" }
        val temporary = File(directory, "${target.name}.importing")
        val digest = MessageDigest.getInstance("SHA-256")
        val maximum = if (role == ModelFile.TOKENS) MAX_TOKENS_BYTES else MAX_MODEL_BYTES
        var bytes = 0L
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(temporary).use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        val allowed = minOf(buffer.size.toLong(), maximum + 1 - bytes).toInt()
                        val read = input.read(buffer, 0, allowed)
                        if (read < 0) break
                        if (read == 0) continue
                        bytes += read
                        if (bytes > maximum) throw IOException("Model file exceeds its configured size limit")
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                    }
                    output.fd.sync()
                }
            } ?: throw IOException("Unable to open model file")
            require(bytes > 0) { "Model file is empty" }
            if (role == ModelFile.TOKENS) {
                val valid = temporary.inputStream().bufferedReader().use { reader ->
                    var found = false
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isNotBlank()) found = true
                    }
                    found
                }
                require(valid) { "Invalid tokens file" }
            } else {
                require(temporary.inputStream().use { input -> input.read() == ONNX_FIELD_ONE_VARINT }) {
                    "The selected file is not an ONNX protobuf model"
                }
            }
            replace(temporary, target)
            val existingHashes = ModelFile.entries.associateWith { model ->
                if (model == role) digest.digest().toHex() else file(model).takeIf(File::isFile)?.sha256()
            }
            val encoder = existingHashes[ModelFile.ENCODER]
            val decoder = existingHashes[ModelFile.DECODER]
            val tokens = existingHashes[ModelFile.TOKENS]
            if (encoder != null && decoder != null && tokens != null) {
                val manifest = ModelManifest(encoderSha256 = encoder, decoderSha256 = decoder, tokensSha256 = tokens)
                val manifestTemp = File(directory, "manifest.importing")
                manifestTemp.writeText(json.encodeToString(ModelManifest.serializer(), manifest))
                replace(manifestTemp, manifestFile)
            }
            return status()
        } catch (error: Throwable) {
            temporary.delete()
            throw error
        }
    }

    /** Loads, checks and installs the standard model. */
    @Synchronized
    fun download(progress: (Long) -> Unit): Status {
        val files = SpeechModelDownload.fetch(directory, progress = progress)
        files.forEach { (role, source) -> replace(source, file(role)) }
        val hashes = SpeechModelDownload.parts.associate { it.role to it.sha256 }
        val manifest = ModelManifest(
            encoderSha256 = hashes.getValue(ModelFile.ENCODER),
            decoderSha256 = hashes.getValue(ModelFile.DECODER),
            tokensSha256 = hashes.getValue(ModelFile.TOKENS),
            source = SpeechModelDownload.SOURCE,
        )
        val temporary = File(directory, "manifest.importing")
        temporary.writeText(json.encodeToString(ModelManifest.serializer(), manifest))
        replace(temporary, manifestFile)
        return status()
    }

    fun file(role: ModelFile): File = File(directory, role.fileName)

    enum class ModelFile(val fileName: String) {
        ENCODER("encoder.onnx"),
        DECODER("decoder.onnx"),
        TOKENS("tokens.txt"),
    }

    companion object {
        private const val MAX_MODEL_BYTES = 2L * 1024 * 1024 * 1024
        private const val MAX_TOKENS_BYTES = 16L * 1024 * 1024
        private const val ONNX_FIELD_ONE_VARINT = 0x08

        private fun File.sha256(): String {
            val digest = MessageDigest.getInstance("SHA-256")
            inputStream().use { input ->
                val buffer = ByteArray(128 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read > 0) digest.update(buffer, 0, read)
                }
            }
            return digest.digest().toHex()
        }

        private fun replace(source: File, destination: File) {
            com.purpleindustries.aicallnotes.security.ObjectVault.atomicReplace(source, destination)
        }

        private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    }
}
