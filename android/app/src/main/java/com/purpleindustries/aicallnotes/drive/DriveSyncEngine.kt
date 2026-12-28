package com.purpleindustries.aicallnotes.drive

import android.content.Context
import com.purpleindustries.aicallnotes.core.ArchiveEnvelope
import com.purpleindustries.aicallnotes.security.ObjectVault
import com.purpleindustries.aicallnotes.security.RecoveryKeyManager
import com.purpleindustries.aicallnotes.storage.ArchiveStore
import java.io.File

class DriveSyncEngine(
    context: Context,
    private val archive: ArchiveStore,
    private val auth: DriveAuthManager,
    private val recovery: RecoveryKeyManager,
) {
    private val client = DriveClient()
    private val cache = File(context.noBackupFilesDir, "drive-encrypted-work").apply { mkdirs() }

    suspend fun backupAll(): BackupResult {
        check(auth.isConnected()) { "Connect Google Drive before starting a backup" }
        val candidates = archive.list().filter {
            it.record.consent.status == "granted" && it.native.syncState != "drive_verified"
        }.take(MAX_BATCH)
        val token = auth.freshAccessToken()
        val folder = client.ensureFolder(token)
        val portable = ObjectVault(recovery.protector())
        var completed = 0
        candidates.forEach { envelope ->
            val id = envelope.record.id
            if (envelope.native.audioObject != null) {
                val encryptedAudio = File(cache, "$id.audio.out")
                try {
                    archive.decryptedAudio(id).use { input ->
                        portable.encrypt(input, encryptedAudio, audioAad(id), ObjectVault.MAX_OBJECT_BYTES)
                    }
                    client.upload(token, folder, encryptedAudio, "$id.audio.acn", id, "audio")
                } finally {
                    encryptedAudio.delete()
                }
            }
            val encryptedMetadata = File(cache, "$id.metadata.out")
            try {
                portable.encryptBytes(archive.portableMetadata(id), encryptedMetadata, metadataAad(id))
                client.upload(token, folder, encryptedMetadata, "$id.metadata.acn", id, "metadata")
            } finally {
                encryptedMetadata.delete()
            }
            val current = archive.get(id) ?: return@forEach
            archive.save(current.copy(native = current.native.copy(syncState = "drive_verified")))
            completed++
        }
        return BackupResult(completed, candidates.size >= MAX_BATCH)
    }

    suspend fun restoreAll(): Int {
        check(auth.isConnected()) { "Connect Google Drive before restoring" }
        val token = auth.freshAccessToken()
        val folder = client.ensureFolder(token)
        val files = client.list(token, folder)
        val portable = ObjectVault(recovery.protector())
        var restored = 0
        files.filter { it.kind == "metadata" && it.callId != null }.sortedBy { it.name }.forEach { remoteMetadata ->
            val id = requireNotNull(remoteMetadata.callId)
            val metadataFile = File(cache, "$id.metadata.in")
            val audioFile = File(cache, "$id.audio.in")
            try {
                client.download(token, remoteMetadata, metadataFile)
                val metadata = portable.decryptBytes(metadataFile, metadataAad(id))
                val remoteAudio = files.firstOrNull { it.callId == id && it.kind == "audio" }
                if (remoteAudio != null) client.download(token, remoteAudio, audioFile)
                val input = if (remoteAudio != null) portable.openDecrypted(audioFile, audioAad(id)) else null
                input?.use { archive.restoreBackup(metadata, it) } ?: archive.restoreBackup(metadata, null)
                restored++
            } finally {
                metadataFile.delete()
                audioFile.delete()
            }
        }
        return restored
    }

    data class BackupResult(val completed: Int, val moreAvailable: Boolean)

    companion object {
        private const val MAX_BATCH = 100
        private fun metadataAad(id: String) = "ai-call-notes/drive/metadata/$id"
        private fun audioAad(id: String) = "ai-call-notes/drive/audio/$id"
    }
}
