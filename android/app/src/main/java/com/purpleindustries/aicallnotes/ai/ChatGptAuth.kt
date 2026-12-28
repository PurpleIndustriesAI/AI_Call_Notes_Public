package com.purpleindustries.aicallnotes.ai

import com.purpleindustries.aicallnotes.ai.ChatGptProtocol.text
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.UUID
import kotlinx.serialization.Serializable

/** Where the sign in is kept. The app encrypts it with a key that never leaves the phone. */
interface ChatGptStore {
    fun load(): ChatGptAccount?
    fun save(account: ChatGptAccount)
}

/** After signing out only the host and client numbers stay, as OpenAI asks. */
@Serializable
data class ChatGptAccount(
    val hostId: String,
    val clientId: String? = null,
    val subject: String? = null,
    val email: String? = null,
    val idToken: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val expiresAt: Long = 0,
) {
    val connected get() = refreshToken != null || accessToken != null
    fun signedOut() = copy(email = null, idToken = null, accessToken = null, refreshToken = null, expiresAt = 0)

    override fun toString() = "ChatGptAccount(connected=$connected)"
}

class ChatGptSignInRequired(message: String) : Exception(message)

/** "Continue with ChatGPT" in the browser of the phone. The password never passes through this app. */
class ChatGptAuth(
    private val store: ChatGptStore,
    private val http: ChatGptHttp = ChatGptHttp(),
    private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    @Volatile private var listener: ServerSocket? = null
    private val tokenLock = Any()

    fun account(): ChatGptAccount? = store.load()?.takeIf { it.connected }

    /** Blocks until the browser comes back. A new call replaces an attempt that was left open. */
    fun connect(openBrowser: (String) -> Unit): ChatGptAccount {
        cancel()
        val saved = store.load() ?: ChatGptAccount("urn:uuid:${UUID.randomUUID()}").also(store::save)
        return ServerSocket(0, 8, InetAddress.getByName(LOOPBACK)).use { server ->
            listener = server
            val attempt = ChatGptProtocol.Attempt(
                clientId = saved.clientId,
                hostId = saved.hostId,
                redirectUri = "http://$LOOPBACK:${server.localPort}${ChatGptProtocol.CALLBACK_PATH}",
                idTokenHint = saved.idToken,
            )
            openBrowser(ChatGptProtocol.authorizeUrl(http.authorizeEndpoint, attempt))
            finish(saved, attempt, waitForAnswer(server, attempt))
        }
    }

    fun cancel() {
        runCatching { listener?.close() }
        listener = null
    }

    /** A valid access token, renewed when it is about to end. One renewal at a time, because each one replaces the last. */
    fun accessToken(renew: Boolean = false): String = synchronized(tokenLock) {
        val account = account() ?: throw ChatGptSignInRequired("Connect ChatGPT first")
        if (!renew && account.accessToken != null && account.expiresAt - RENEW_EARLY_SECONDS > nowSeconds()) return account.accessToken
        val refresh = account.refreshToken ?: throw signInAgain(account)
        val reply = http.token(
            mapOf(
                "grant_type" to "refresh_token",
                "client_id" to requireNotNull(account.clientId),
                "refresh_token" to refresh,
                "resource" to ChatGptProtocol.RESOURCE,
            ),
        )
        if (ChatGptProtocol.errorCode(reply.body) in ENDED_SESSIONS) throw signInAgain(account)
        if (reply.code !in 200..299) throw IOException("ChatGPT could not renew the sign in (HTTP ${reply.code})")
        val updated = account.withTokens(reply.body)
        store.save(updated)
        requireNotNull(updated.accessToken)
    }

    /** True when OpenAI confirmed it. The tokens on this phone are removed in every case. */
    fun disconnect(): Boolean = synchronized(tokenLock) {
        cancel()
        val account = account() ?: return true
        val confirmed = account.refreshToken == null || runCatching {
            http.revoke(mapOf("token" to account.refreshToken, "token_type_hint" to "refresh_token", "client_id" to account.clientId.orEmpty())).code == 200
        }.getOrDefault(false)
        store.save(account.signedOut())
        confirmed
    }

    private fun signInAgain(account: ChatGptAccount): ChatGptSignInRequired {
        store.save(account.signedOut())
        return ChatGptSignInRequired("The ChatGPT sign in has ended. Connect ChatGPT again")
    }

    private fun finish(saved: ChatGptAccount, attempt: ChatGptProtocol.Attempt, answer: Map<String, String>): ChatGptAccount {
        answer["error"]?.let { error ->
            throw ChatGptSignInRequired(if (error == "access_denied") "ChatGPT was not connected" else "ChatGPT could not sign in ($error)")
        }
        val code = requireNotNull(answer["code"]) { "ChatGPT sent no sign in code. Try again" }
        val clientId = ChatGptProtocol.issuedClient(attempt, answer)
        val reply = http.token(
            mapOf(
                "grant_type" to "authorization_code",
                "client_id" to clientId,
                "code" to code,
                "code_verifier" to attempt.verifier,
                "redirect_uri" to attempt.redirectUri,
                "resource" to ChatGptProtocol.RESOURCE,
            ),
        )
        if (reply.code !in 200..299) throw IOException("ChatGPT could not finish the sign in (HTTP ${reply.code}). Try again")
        val tokens = ChatGptProtocol.parse(reply.body)
        val idToken = requireNotNull(tokens.text("id_token")) { "ChatGPT sent an incomplete sign in. Try again" }
        val identity = ChatGptProtocol.validateIdToken(idToken, http.keys(), clientId, attempt.nonce, nowSeconds())
        if (saved.subject != null && saved.subject != identity.subject) {
            store.save(ChatGptAccount(saved.hostId))
            throw ChatGptSignInRequired("This is a different ChatGPT account. Tap Continue with ChatGPT again to use it")
        }
        val granted = tokens.text("scope").orEmpty().split(' ')
        val registered = saved.copy(clientId = clientId, subject = identity.subject, email = identity.email)
        if (ChatGptProtocol.PLAN_SCOPE !in granted) {
            store.save(registered.signedOut())
            throw ChatGptSignInRequired("The use of your ChatGPT plan was not allowed. Connect again and allow it")
        }
        return registered.withTokens(reply.body).also(store::save)
    }

    private fun ChatGptAccount.withTokens(body: String): ChatGptAccount {
        val tokens = ChatGptProtocol.parse(body)
        return copy(
            idToken = tokens.text("id_token") ?: idToken,
            accessToken = requireNotNull(tokens.text("access_token")) { "ChatGPT sent no access. Try again" },
            refreshToken = tokens.text("refresh_token") ?: refreshToken,
            expiresAt = nowSeconds() + (tokens.text("expires_in")?.toLongOrNull() ?: 0),
        )
    }

    /** Only an answer with the right state ends the wait, so another app on the phone cannot end or fake it. */
    private fun waitForAnswer(server: ServerSocket, attempt: ChatGptProtocol.Attempt): Map<String, String> {
        val end = System.nanoTime() + WAIT_MS * 1_000_000L
        while (true) {
            val left = (end - System.nanoTime()) / 1_000_000L
            if (left <= 0) throw ChatGptSignInRequired("The ChatGPT sign in took too long. Try again")
            server.soTimeout = left.toInt()
            val socket = try {
                server.accept()
            } catch (_: SocketTimeoutException) {
                continue
            } catch (_: IOException) {
                throw ChatGptSignInRequired("The ChatGPT sign in was stopped")
            }
            socket.use { answerFrom(it, attempt) }?.let { return it }
        }
    }

    private fun answerFrom(socket: Socket, attempt: ChatGptProtocol.Attempt): Map<String, String>? = runCatching {
        socket.soTimeout = 5_000
        val line = StringBuilder()
        val input = socket.getInputStream()
        while (line.length < MAX_REQUEST_LINE) {
            val next = input.read()
            if (next < 0 || next == '\n'.code) break
            line.append(next.toChar())
        }
        val target = line.split(' ').getOrNull(1).orEmpty()
        val answer = if (target.substringBefore('?') == ChatGptProtocol.CALLBACK_PATH) ChatGptProtocol.query(target) else emptyMap()
        val accepted = line.startsWith("GET ") && answer["state"] == attempt.state
        val page = if (accepted) "You can go back to AI Call Notes now." else "This page belongs to no sign in."
        val html = "<!doctype html><meta name=viewport content=\"width=device-width\"><title>AI Call Notes</title>" +
            "<body style=\"font:1.3rem system-ui;padding:2rem\">$page"
        runCatching {
            socket.getOutputStream().write(
                ("HTTP/1.1 ${if (accepted) "200 OK" else "404 Not Found"}\r\nContent-Type: text/html; charset=utf-8\r\n" +
                    "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Length: ${html.length}\r\nConnection: close\r\n\r\n$html").toByteArray(),
            )
        }
        answer.takeIf { accepted }
    }.getOrNull()

    private companion object {
        const val LOOPBACK = "127.0.0.1"
        const val WAIT_MS = 10 * 60 * 1000
        const val MAX_REQUEST_LINE = 16_384
        const val RENEW_EARLY_SECONDS = 120
        val ENDED_SESSIONS = setOf(
            "invalid_grant", "invalid_refresh_token", "token_expired", "refresh_token_expired", "refresh_token_invalidated", "refresh_token_reused",
        )
    }
}
