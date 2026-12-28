package com.purpleindustries.aicallnotes.ai

import java.io.BufferedReader
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Small HTTPS calls to OpenAI. Tests replace the addresses. */
class ChatGptHttp(
    private val authBase: String = ChatGptProtocol.ISSUER,
    private val apiBase: String = ChatGptProtocol.RESOURCE,
) {
    data class Reply(val code: Int, val body: String)

    val authorizeEndpoint get() = "$authBase/api/accounts/authorize"

    fun token(values: Map<String, String>): Reply = post("$authBase/api/accounts/oauth/token", values)
    fun revoke(values: Map<String, String>): Reply = post("$authBase/api/accounts/oauth/revoke", values)
    fun keys(): String = get("$authBase/.well-known/jwks.json", null).also { it.requireSuccess("signature keys") }.body
    fun models(accessToken: String): Reply = get("$apiBase/models", accessToken)

    /** Reads the stream until it is complete. A stream that stops early is a failure. */
    fun respond(accessToken: String, body: String): Reply {
        val connection = open("$apiBase/responses", accessToken).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        return connection.use {
            it.outputStream.use { output -> output.write(body.toByteArray()) }
            if (it.responseCode !in 200..299) it.reply() else Reply(it.responseCode, it.inputStream.bufferedReader().use(::readStream))
        }
    }

    private fun readStream(reader: BufferedReader): String {
        val text = StringBuilder()
        for (line in reader.lineSequence()) {
            if (!line.startsWith("data:")) continue
            val data = line.removePrefix("data:").trim()
            if (!data.startsWith("{")) continue
            val event = ChatGptProtocol.parse(data)
            with(ChatGptProtocol) {
                when (event.text("type")) {
                    "response.output_text.delta" -> text.append(event.text("delta").orEmpty())
                    "response.completed" -> return text.toString()
                    "response.failed", "response.incomplete", "error" -> throw IOException("ChatGPT stopped before the notes were ready")
                }
            }
        }
        throw IOException("The connection to ChatGPT ended before the notes were ready")
    }

    private fun get(url: String, accessToken: String?): Reply = open(url, accessToken).use { it.reply() }

    private fun post(url: String, values: Map<String, String>): Reply = open(url, null).apply {
        requestMethod = "POST"
        doOutput = true
        setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
    }.use {
        it.outputStream.use { output -> output.write(ChatGptProtocol.form(values).toByteArray()) }
        it.reply()
    }

    private fun open(url: String, accessToken: String?) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20_000
        readTimeout = 120_000
        instanceFollowRedirects = false
        accessToken?.let { setRequestProperty("Authorization", "Bearer $it") }
    }

    private fun HttpURLConnection.reply() =
        Reply(responseCode, (if (responseCode in 200..299) inputStream else errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty())

    private fun Reply.requireSuccess(what: String) {
        if (code !in 200..299) throw IOException("OpenAI did not send its $what (HTTP $code)")
    }

    private fun <T> HttpURLConnection.use(block: (HttpURLConnection) -> T): T = try { block(this) } finally { disconnect() }
}
