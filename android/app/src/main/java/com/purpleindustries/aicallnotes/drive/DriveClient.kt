package com.purpleindustries.aicallnotes.drive

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import kotlin.random.Random
import kotlinx.coroutines.delay
import org.json.JSONObject

/** Minimal Drive v3 REST transport with normal TLS verification and resumable encrypted uploads. */
class DriveClient {
    data class RemoteFile(val id: String, val name: String, val size: Long, val md5: String?, val callId: String?, val kind: String?)
    data class UploadReceipt(val id: String, val size: Long, val md5Verified: Boolean)

    suspend fun ensureFolder(token: String): String {
        val query = "name = '$FOLDER_NAME' and mimeType = 'application/vnd.google-apps.folder' and trashed = false"
        val existing = request("GET", "/drive/v3/files?q=${query.enc()}&fields=files(id)&pageSize=10", token).json()
        val files = existing.getJSONArray("files")
        if (files.length() > 0) return files.getJSONObject(0).getString("id")
        val body = JSONObject().put("name", FOLDER_NAME).put("mimeType", "application/vnd.google-apps.folder")
        return request("POST", "/drive/v3/files?fields=id", token, body).json().getString("id")
    }

    suspend fun upload(token: String, folderId: String, file: File, name: String, callId: String, kind: String): UploadReceipt {
        val digest = md5(file)
        val existing = find(token, folderId, callId, kind)
        val metadata = JSONObject()
            .put("name", name)
            .put("appProperties", JSONObject().put("callId", callId).put("kind", kind))
        val path: String
        val method: String
        if (existing == null) {
            metadata.put("parents", org.json.JSONArray().put(folderId))
            path = "/upload/drive/v3/files?uploadType=resumable"
            method = "POST"
        } else {
            if (existing.size == file.length() && existing.md5?.equals(digest, true) == true) {
                return UploadReceipt(existing.id, existing.size, true)
            }
            path = "/upload/drive/v3/files/${existing.id}?uploadType=resumable"
            method = "PATCH"
        }
        val session = request(method, path, token, metadata).apply {
            if (code !in 200..299) throw IOException("Drive resumable session failed with HTTP $code")
        }.header("Location") ?: throw IOException("Drive did not provide a resumable upload location")
        var offset = 0L
        repeat(4) { attempt ->
            val response = put(session, token, file, offset)
            if (response.code in 200..299) {
                val remote = response.json()
                val remoteMd5 = remote.optString("md5Hash").ifBlank { null }
                val size = remote.optString("size").toLongOrNull() ?: file.length()
                require(size == file.length()) { "Drive returned a different encrypted object size" }
                require(remoteMd5?.equals(digest, true) == true) { "Drive encrypted-object MD5 verification failed" }
                return UploadReceipt(remote.getString("id"), size, true)
            }
            if (response.code != 308 && response.code !in RETRYABLE) throw IOException("Drive upload failed with HTTP ${response.code}")
            offset = serverOffset(session, token, file.length())
            if (offset == file.length()) {
                val completed = find(token, folderId, callId, kind)
                if (completed != null && completed.size == file.length() && completed.md5?.equals(digest, true) == true) {
                    return UploadReceipt(completed.id, completed.size, true)
                }
            }
            if (attempt < 3) delay((500L shl attempt) + Random.nextLong(0, 250))
        }
        throw IOException("Drive upload did not complete after bounded retries")
    }

    suspend fun list(token: String, folderId: String): List<RemoteFile> {
        val result = mutableListOf<RemoteFile>()
        var page: String? = null
        repeat(100) {
            var path = "/drive/v3/files?q=${"'$folderId' in parents and trashed = false".enc()}" +
                "&fields=nextPageToken,files(id,name,size,md5Hash,appProperties)&pageSize=100"
            if (page != null) path += "&pageToken=${page!!.enc()}"
            val json = request("GET", path, token).json()
            json.getJSONArray("files").let { files ->
                for (index in 0 until files.length()) {
                    val item = files.getJSONObject(index)
                    val properties = item.optJSONObject("appProperties")
                    result += RemoteFile(
                        id = item.getString("id"),
                        name = item.optString("name"),
                        size = item.optString("size").toLongOrNull() ?: -1,
                        md5 = item.optString("md5Hash").ifBlank { null },
                        callId = properties?.optString("callId"),
                        kind = properties?.optString("kind"),
                    )
                }
            }
            page = json.optString("nextPageToken").ifBlank { null }
            if (page == null) return result
        }
        throw IOException("Drive listing exceeded the bounded page count")
    }

    fun download(token: String, remote: RemoteFile, destination: File) {
        val temporary = File(destination.parentFile, "${destination.name}.downloading")
        try {
            val connection = open("https://www.googleapis.com/drive/v3/files/${remote.id}?alt=media", token)
            if (connection.responseCode != 200) throw IOException("Drive download failed with HTTP ${connection.responseCode}")
            FileOutputStream(temporary).use { output ->
                connection.inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_REMOTE_BYTES) throw IOException("Remote object exceeds the size limit")
                        output.write(buffer, 0, read)
                    }
                    output.fd.sync()
                }
            }
            require(remote.size < 0 || temporary.length() == remote.size) { "Downloaded object size mismatch" }
            require(remote.md5 == null || md5(temporary).equals(remote.md5, true)) { "Downloaded object hash mismatch" }
            com.purpleindustries.aicallnotes.security.ObjectVault.atomicReplace(temporary, destination)
        } catch (error: Throwable) {
            temporary.delete()
            throw error
        }
    }

    private suspend fun serverOffset(session: String, token: String, size: Long): Long {
        val connection = open(session, token)
        connection.requestMethod = "PUT"
        connection.setRequestProperty("Content-Range", "bytes */$size")
        connection.setFixedLengthStreamingMode(0)
        connection.doOutput = true
        connection.outputStream.use {}
        if (connection.responseCode in 200..299) return size
        if (connection.responseCode != 308) throw IOException("Drive resume status failed with HTTP ${connection.responseCode}")
        val range = connection.headerFields.entries.firstOrNull { it.key.equals("Range", true) }?.value?.firstOrNull()
        return range?.substringAfter("bytes=0-", "")?.toLongOrNull()?.plus(1) ?: 0L
    }

    private fun put(session: String, token: String, file: File, offset: Long): Response {
        val connection = open(session, token)
        connection.requestMethod = "PUT"
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/octet-stream")
        connection.setRequestProperty("Content-Range", "bytes $offset-${file.length() - 1}/${file.length()}")
        connection.setFixedLengthStreamingMode(file.length() - offset)
        file.inputStream().use { input ->
            var remaining = offset
            val buffer = ByteArray(64 * 1024)
            while (remaining > 0) {
                val skipped = input.skip(remaining)
                if (skipped > 0) remaining -= skipped else if (input.read() < 0) throw IOException("Upload source changed") else remaining--
            }
            connection.outputStream.use { output ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                }
            }
        }
        return response(connection)
    }

    private suspend fun find(token: String, folderId: String, callId: String, kind: String): RemoteFile? =
        list(token, folderId).firstOrNull { it.callId == callId && it.kind == kind }

    private fun request(method: String, path: String, token: String, body: JSONObject? = null): Response {
        val connection = open("https://www.googleapis.com$path", token)
        connection.requestMethod = method
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            val bytes = body.toString().toByteArray()
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
        }
        return response(connection)
    }

    private fun open(url: String, token: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 60_000
        setRequestProperty("Authorization", "Bearer $token")
        setRequestProperty("Accept", "application/json")
    }

    private fun response(connection: HttpURLConnection): Response {
        val code = connection.responseCode
        val stream = if (code in 200..399) connection.inputStream else connection.errorStream
        val bytes = stream?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var count = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                count += read
                if (count > 2_000_000) throw IOException("Drive response exceeded the metadata limit")
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        } ?: ByteArray(0)
        val location = connection.headerFields.entries.firstOrNull { it.key.equals("Location", true) }?.value?.firstOrNull()
        connection.disconnect()
        if (code !in 200..299 && code != 308 && code !in RETRYABLE) throw IOException("Drive request failed with HTTP $code")
        return Response(code, bytes, location)
    }

    private data class Response(val code: Int, val bytes: ByteArray, val location: String?) {
        fun json(): JSONObject = if (bytes.isEmpty()) JSONObject() else JSONObject(bytes.decodeToString())
        fun header(name: String): String? = if (name.equals("Location", true)) location else null
    }

    private fun String.enc(): String = URLEncoder.encode(this, "UTF-8")

    private fun md5(file: File): String {
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val FOLDER_NAME = "purple-industries-call-archive"
        private const val MAX_REMOTE_BYTES = 300L * 1024 * 1024
        private val RETRYABLE = setOf(408, 429, 500, 502, 503, 504)
    }
}
