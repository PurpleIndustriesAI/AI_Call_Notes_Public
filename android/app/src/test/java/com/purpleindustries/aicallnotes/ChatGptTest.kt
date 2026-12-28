package com.purpleindustries.aicallnotes

import com.purpleindustries.aicallnotes.ai.CallNotesPrompt
import com.purpleindustries.aicallnotes.ai.ChatGptAccount
import com.purpleindustries.aicallnotes.ai.ChatGptAuth
import com.purpleindustries.aicallnotes.ai.ChatGptHttp
import com.purpleindustries.aicallnotes.ai.ChatGptNotes
import com.purpleindustries.aicallnotes.ai.ChatGptProtocol
import com.purpleindustries.aicallnotes.ai.ChatGptSignInRequired
import com.purpleindustries.aicallnotes.ai.ChatGptStore
import com.purpleindustries.aicallnotes.ai.ChatGptUnavailable
import com.purpleindustries.aicallnotes.core.ArchiveEnvelope
import com.purpleindustries.aicallnotes.core.CallRecord
import com.purpleindustries.aicallnotes.processing.AutomaticNotes
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The whole ChatGPT path against a stand in for OpenAI: sign in, renewal, notes, limits and sign out. */
class ChatGptTest {
    private class Memory : ChatGptStore {
        @Volatile var value: ChatGptAccount? = null
        override fun load() = value
        override fun save(account: ChatGptAccount) { value = account }
    }

    private val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private var now = 1_000_000L
    private var nonce = ""
    private var subject = "person-1"
    private var scope = "openid ${ChatGptProtocol.PLAN_SCOPE}"
    private var refreshAnswer: TinyServer.Answer? = null
    private var responses = mutableListOf<TinyServer.Answer>()
    private val memory = Memory()

    private val server = TinyServer { request ->
        val path = request.target.substringBefore('?')
        when {
            path.endsWith("jwks.json") -> TinyServer.Answer(200, jwks())
            path.endsWith("/oauth/token") && "refresh_token" in ChatGptProtocol.query("?${request.body}")["grant_type"].orEmpty() ->
                refreshAnswer ?: TinyServer.Answer(200, """{"access_token":"access-2","refresh_token":"refresh-2","expires_in":3600}""")
            path.endsWith("/oauth/token") -> TinyServer.Answer(
                200, """{"access_token":"access-1","refresh_token":"refresh-1","id_token":"${idToken()}","expires_in":3600,"scope":"$scope"}""",
            )
            path.endsWith("/oauth/revoke") -> TinyServer.Answer(200, "")
            path.endsWith("/models") -> TinyServer.Answer(200, """{"models":[{"slug":"hidden","visibility":"hide"},{"slug":"best","visibility":"list"}]}""")
            path.endsWith("/responses") -> responses.removeAt(0)
            else -> TinyServer.Answer(404, "")
        }
    }
    private val http = ChatGptHttp(server.address, "${server.address}/v1")
    private val auth = ChatGptAuth(memory, http) { now }
    private val notes = ChatGptNotes(auth, http)

    @After fun stop() = server.close()

    private fun jwks(): String {
        val key = keys.public as RSAPublicKey
        fun number(value: java.math.BigInteger) = encoder.encodeToString(value.toByteArray().dropWhile { it == 0.toByte() }.toByteArray())
        return """{"keys":[{"kid":"k1","kty":"RSA","n":"${number(key.modulus)}","e":"${number(key.publicExponent)}"}]}"""
    }

    private fun idToken(audience: String = "oaiapp_1", expires: Long = now + 600, issuer: String = ChatGptProtocol.ISSUER, usedNonce: String = nonce): String {
        val head = encoder.encodeToString("""{"alg":"RS256","kid":"k1"}""".toByteArray())
        val body = encoder.encodeToString("""{"iss":"$issuer","aud":"$audience","exp":$expires,"nonce":"$usedNonce","sub":"$subject","email":"a@example.com"}""".toByteArray())
        val signature = Signature.getInstance("SHA256withRSA").run { initSign(keys.private); update("$head.$body".toByteArray()); sign() }
        return "$head.$body.${encoder.encodeToString(signature)}"
    }

    private fun visit(address: String) = (URL(address).openConnection() as HttpURLConnection).run { responseCode.also { disconnect() } }

    /** Plays the browser: OpenAI sends the person back to the address in the request. */
    private fun browser(answer: (Map<String, String>) -> String = { "code=c1&state=${it["state"]}&client_id=oaiapp_1" }): (String) -> Unit = { url ->
        val sent = ChatGptProtocol.query(url)
        nonce = sent.getValue("nonce")
        thread(isDaemon = true) { visit("${sent["redirect_uri"]}?${answer(sent)}") }
    }

    private fun stream(vararg events: String) = TinyServer.Answer(200, events.joinToString("") { "event: x\ndata: $it\n\n" })
    private fun delta(text: String) = """{"type":"response.output_text.delta","delta":${kotlinx.serialization.json.JsonPrimitive(text)}}"""
    private val done = """{"type":"response.completed"}"""

    @Test fun theFirstSignInSendsWhatOpenAiAsksForAndIsSaved() {
        var address = ""
        val open = browser()
        val account = auth.connect { address = it; open(it) }
        val sent = ChatGptProtocol.query(address)
        assertEquals(ChatGptProtocol.NEW_CLIENT, sent["client_id"])
        assertEquals("AI Call Notes", sent["agent_name_hint"])
        assertTrue(sent.getValue("ext_agent_host_id").startsWith("urn:uuid:"))
        assertTrue(sent.getValue("redirect_uri").matches(Regex("http://127\\.0\\.0\\.1:\\d+/auth/callback")))
        assertTrue(ChatGptProtocol.PLAN_SCOPE in sent.getValue("scope"))
        val exchange = ChatGptProtocol.query("?" + server.requests.first { it.target.endsWith("/oauth/token") }.body)
        assertEquals("oaiapp_1", exchange["client_id"])
        assertEquals(sent["redirect_uri"], exchange["redirect_uri"])
        val challenge = encoder.encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(exchange.getValue("code_verifier").toByteArray()))
        assertEquals(sent["code_challenge"], challenge)
        assertTrue(account.connected)
        assertEquals("a@example.com", auth.account()?.email)
        assertFalse("Tokens must not reach a log", account.toString().contains("access-1"))
    }

    @Test fun anAnswerFromAnotherAppDoesNotEndTheSignIn() {
        val open = browser()
        val codes = mutableListOf<Int>()
        auth.connect { url ->
            thread { codes += visit("${ChatGptProtocol.query(url)["redirect_uri"]}?code=evil&state=wrong"); open(url) }
        }
        assertEquals(listOf(404), codes)
        assertEquals("access-1", memory.value?.accessToken)
    }

    @Test fun aRefusalOrAMissingPermissionConnectsNothing() {
        assertThrows(ChatGptSignInRequired::class.java) { auth.connect(browser { "error=access_denied&state=${it["state"]}" }) }
        assertNull(auth.account())
        scope = "openid email"
        assertThrows(ChatGptSignInRequired::class.java) { auth.connect(browser()) }
        assertNull(auth.account())
        assertEquals("The registration stays for the next try", "oaiapp_1", memory.value?.clientId)
    }

    @Test fun aReturningPersonKeepsTheRegistration() {
        auth.connect(browser())
        val host = memory.value?.hostId
        assertTrue(auth.disconnect())
        assertTrue(server.requests.any { it.target.endsWith("/oauth/revoke") && "refresh-1" in it.body })
        assertNull(auth.account())
        assertNull(memory.value?.idToken)
        var address = ""
        val open = browser { "code=c2&state=${it["state"]}" }
        auth.connect { address = it; open(it) }
        val sent = ChatGptProtocol.query(address)
        assertEquals("oaiapp_1", sent["client_id"])
        assertNull(sent["agent_name_hint"])
        assertEquals(host, sent["ext_agent_host_id"])
        subject = "person-2"
        assertThrows(ChatGptSignInRequired::class.java) { auth.connect(browser { "code=c3&state=${it["state"]}" }) }
    }

    @Test fun theSignInCanBeStopped() {
        assertThrows(ChatGptSignInRequired::class.java) { auth.connect { thread { Thread.sleep(200); auth.cancel() } } }
    }

    @Test fun aWrongIdTokenIsRefused() {
        fun check(token: String) = ChatGptProtocol.validateIdToken(token, jwks(), "oaiapp_1", "n", now)
        assertEquals("person-1", check(idToken(usedNonce = "n")).subject)
        listOf(
            idToken(usedNonce = "other"), idToken(audience = "other", usedNonce = "n"), idToken(expires = now - 100, usedNonce = "n"),
            idToken(issuer = "https://example.com", usedNonce = "n"), idToken(usedNonce = "n").dropLast(6) + "AAAAAA",
        ).forEach { assertThrows(IllegalArgumentException::class.java) { check(it) } }
    }

    @Test fun accessIsRenewedBeforeItEndsAndAnEndedSessionIsRemoved() {
        auth.connect(browser())
        assertEquals("access-1", auth.accessToken())
        now += 3_500
        assertEquals("access-2", auth.accessToken())
        assertEquals("refresh-2", memory.value?.refreshToken)
        now += 3_500
        refreshAnswer = TinyServer.Answer(503, "")
        assertThrows(IOException::class.java) { auth.accessToken() }
        assertTrue("A short fault must not sign the person out", auth.account() != null)
        refreshAnswer = TinyServer.Answer(400, """{"error":"invalid_grant"}""")
        assertThrows(ChatGptSignInRequired::class.java) { auth.accessToken() }
        assertNull(auth.account())
    }

    @Test fun notesAreWrittenFromTheTranscript() {
        auth.connect(browser())
        responses += stream(delta("""{"title":"Roof repair","summary":"They agreed on Monday.","""), delta(""""to_do":["Ana sends the invoice"]}"""), done)
        val result = notes.write("Hello \"Ana\"")
        assertEquals("Roof repair", result.title)
        assertEquals("They agreed on Monday.\n\nTo do\n• Ana sends the invoice", result.summary)
        val request = server.requests.last()
        val body = ChatGptProtocol.parse(request.body)
        assertEquals("Bearer access-1", request.headers["authorization"])
        assertEquals(setOf("model", "instructions", "input", "store", "stream"), body.keys)
        assertEquals("\"best\"", body["model"].toString())
        assertEquals("false", body["store"].toString())
        assertEquals("true", body["stream"].toString())
    }

    @Test fun faultsOfChatGptAreToldApart() {
        auth.connect(browser())
        responses += TinyServer.Answer(429, """{"error":{"code":"subscription_sharing_usage_limit_exceeded"}}""")
        assertTrue(assertThrows(ChatGptUnavailable::class.java) { notes.write("text") }.message!!.contains("limit"))
        responses += TinyServer.Answer(503, """{"detail":"later"}""")
        assertThrows(IOException::class.java) { notes.write("text") }
        responses += stream(delta("half"))
        assertThrows(IOException::class.java) { notes.write("text") }
        responses += stream(delta("I cannot do that"), done)
        assertThrows(IllegalArgumentException::class.java) { notes.write("text") }
        responses += TinyServer.Answer(401, "{}")
        responses += stream(delta("""{"title":"T","summary":"S","to_do":[]}"""), done)
        assertEquals("One renewal after a refused token", "S", notes.write("text").summary)
        assertThrows(IllegalArgumentException::class.java) { notes.write(" ") }
    }

    @Test fun aTitleOfThePersonStays() {
        fun record(title: String) = ArchiveEnvelope(record = CallRecord(id = "x", sourceApp = "app_owned", title = title, createdAt = "", updatedAt = ""))
        val written = CallNotesPrompt.Notes("New", "Summary")
        assertEquals("New", AutomaticNotes.withNotes(record("Microphone session"), written).record.title)
        val own = AutomaticNotes.withNotes(record("My title"), written)
        assertEquals("My title", own.record.title)
        assertEquals("Summary", own.native.summary)
    }
}
