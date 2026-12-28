package com.purpleindustries.aicallnotes.ai

import com.purpleindustries.aicallnotes.ai.ChatGptProtocol.text
import java.io.IOException
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** The person has to act: a limit, a missing permission or an account that cannot be used. */
class ChatGptUnavailable(message: String) : Exception(message)

/** Sends the text of a transcript, never the sound, and returns the notes. */
class ChatGptNotes(private val auth: ChatGptAuth, private val http: ChatGptHttp = ChatGptHttp()) {
    fun write(transcript: String): CallNotesPrompt.Notes {
        require(transcript.isNotBlank()) { "There is no transcript yet" }
        require(transcript.length <= CallNotesPrompt.MAX_TRANSCRIPT) { "This transcript is too long for ChatGPT" }
        val model = model()
        val body = buildJsonObject {
            put("model", model)
            put("instructions", CallNotesPrompt.INSTRUCTIONS)
            putJsonArray("input") {
                addJsonObject {
                    put("role", "user")
                    put("content", "Transcript:\n$transcript")
                }
            }
            put("store", false)
            put("stream", true)
        }.toString()
        return CallNotesPrompt.read(authorized { http.respond(it, body) }.body)
    }

    private fun model(): String {
        val models = ChatGptProtocol.parse(authorized(http::models).body)["models"]?.jsonArray.orEmpty().map { it.jsonObject }
        return models.firstOrNull { it.text("visibility") == "list" }?.text("slug")
            ?: throw ChatGptUnavailable("Your ChatGPT account offers no model for this app")
    }

    private fun authorized(call: (String) -> ChatGptHttp.Reply): ChatGptHttp.Reply {
        var reply = call(auth.accessToken())
        if (reply.code == 401) reply = call(auth.accessToken(renew = true))
        if (reply.code in 200..299) return reply
        val code = ChatGptProtocol.errorCode(reply.body)
        throw when {
            code == "subscription_sharing_usage_limit_exceeded" -> ChatGptUnavailable("The limit of your ChatGPT plan is reached. Tap Manage usage in Settings")
            code == "subscription_sharing_user_not_eligible" -> ChatGptUnavailable("This ChatGPT account cannot be used here. It needs a Plus or Pro plan")
            reply.code == 401 -> ChatGptUnavailable("ChatGPT did not accept the sign in. Disconnect and connect it again")
            reply.code == 429 || reply.code >= 500 -> IOException("ChatGPT is busy. The app tries again later")
            else -> ChatGptUnavailable("ChatGPT refused the request (${code ?: "HTTP ${reply.code}"})")
        }
    }
}
