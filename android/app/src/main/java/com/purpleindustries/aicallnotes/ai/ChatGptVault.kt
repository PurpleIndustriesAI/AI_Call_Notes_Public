package com.purpleindustries.aicallnotes.ai

import android.content.Context
import com.purpleindustries.aicallnotes.security.ObjectVault
import com.purpleindustries.aicallnotes.security.SecretVault
import java.io.File

/** Keeps the ChatGPT sign in encrypted, outside Android backups. */
class ChatGptVault(context: Context) : ChatGptStore {
    private val file = File(context.noBackupFilesDir, "ai/chatgpt.acn")
    private val vault = ObjectVault(SecretVault())

    @Synchronized
    override fun load(): ChatGptAccount? {
        if (!file.isFile) return null
        return runCatching {
            ChatGptProtocol.json.decodeFromString(ChatGptAccount.serializer(), vault.decryptBytes(file, AAD).decodeToString())
        }.getOrNull()
    }

    @Synchronized
    override fun save(account: ChatGptAccount) {
        file.parentFile?.mkdirs()
        vault.encryptBytes(ChatGptProtocol.json.encodeToString(ChatGptAccount.serializer(), account).toByteArray(), file, AAD)
    }

    private companion object {
        const val AAD = "ai-call-notes/chatgpt-auth/v1"
    }
}
