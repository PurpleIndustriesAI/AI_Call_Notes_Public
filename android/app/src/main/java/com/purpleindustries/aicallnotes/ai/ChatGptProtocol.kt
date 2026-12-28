package com.purpleindustries.aicallnotes.ai

import java.math.BigInteger
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The messages of "Sign in with ChatGPT" for open source apps, without network or Android code.
 * Source: https://developers.openai.com/siwc/token-sharing-open-source
 */
object ChatGptProtocol {
    const val ISSUER = "https://auth.openai.com"
    const val RESOURCE = "https://api.openai.com/v1"
    const val NEW_CLIENT = "dynamic_agent_client"
    const val PLAN_SCOPE = "chatgpt.tokens.use.direct"
    const val CALLBACK_PATH = "/auth/callback"
    private const val SCOPES = "openid profile email offline_access resource.invoke $PLAN_SCOPE"
    private const val APP_NAME = "AI Call Notes"
    private const val CLOCK_SKEW_SECONDS = 60L

    val json = Json { ignoreUnknownKeys = true }
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()

    /** One sign in. Every value is fresh, so an old answer cannot be used again. */
    data class Attempt(
        val clientId: String?,
        val hostId: String,
        val redirectUri: String,
        val idTokenHint: String? = null,
        val state: String = random(),
        val nonce: String = random(),
        val verifier: String = random(),
    )

    data class Identity(val subject: String, val email: String?)

    fun random(): String = encoder.encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))

    fun authorizeUrl(endpoint: String, attempt: Attempt): String {
        val challenge = encoder.encodeToString(MessageDigest.getInstance("SHA-256").digest(attempt.verifier.toByteArray()))
        val values = buildMap {
            put("client_id", attempt.clientId ?: NEW_CLIENT)
            if (attempt.clientId == null) put("agent_name_hint", APP_NAME)
            put("ext_agent_host_id", attempt.hostId)
            attempt.idTokenHint?.let { put("id_token_hint", it) }
            put("response_type", "code")
            put("redirect_uri", attempt.redirectUri)
            put("scope", SCOPES)
            put("resource", RESOURCE)
            put("state", attempt.state)
            put("nonce", attempt.nonce)
            put("code_challenge_method", "S256")
            put("code_challenge", challenge)
        }
        return "$endpoint?${form(values)}"
    }

    fun form(values: Map<String, String>): String =
        values.entries.joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" }

    fun query(target: String): Map<String, String> = target.substringAfter('?', "").split('&').filter { '=' in it }.associate {
        it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8")
    }

    /** The client number that belongs to this answer. */
    fun issuedClient(attempt: Attempt, answer: Map<String, String>): String {
        val answered = answer["client_id"]
        if (attempt.clientId == null) {
            return requireNotNull(answered?.takeIf { it.isNotBlank() && it != NEW_CLIENT }) { "ChatGPT did not finish the registration. Try again" }
        }
        require(answered == null || answered == attempt.clientId) { "ChatGPT answered for a different registration. Try again" }
        return attempt.clientId
    }

    fun validateIdToken(token: String, keys: String, clientId: String, nonce: String, nowSeconds: Long): Identity {
        val parts = token.split('.')
        require(parts.size == 3) { "ChatGPT sent an invalid sign in" }
        val header = parse(decoder.decode(parts[0]).decodeToString())
        require(header.text("alg") == "RS256") { "ChatGPT sent an unsupported signature" }
        val key = parse(keys)["keys"]!!.jsonArray.map { it.jsonObject }
            .firstOrNull { it.text("kid") == header.text("kid") && it.text("kty") == "RSA" }
        requireNotNull(key) { "The signature key of ChatGPT is unknown" }
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(
            RSAPublicKeySpec(BigInteger(1, decoder.decode(key.text("n"))), BigInteger(1, decoder.decode(key.text("e")))),
        )
        val valid = Signature.getInstance("SHA256withRSA").run {
            initVerify(publicKey)
            update("${parts[0]}.${parts[1]}".toByteArray())
            verify(decoder.decode(parts[2]))
        }
        require(valid) { "The signature of the ChatGPT sign in is wrong" }
        val claims = parse(decoder.decode(parts[1]).decodeToString())
        val audience = when (val value = claims["aud"]) {
            is JsonArray -> value.map { it.jsonPrimitive.content }
            is JsonPrimitive -> listOf(value.content)
            else -> emptyList()
        }
        require(claims.text("iss") == ISSUER && clientId in audience) { "The ChatGPT sign in belongs to another app" }
        require((claims.text("exp")?.toLongOrNull() ?: 0) > nowSeconds - CLOCK_SKEW_SECONDS) { "The ChatGPT sign in has expired" }
        require(claims.text("nonce") == nonce) { "The ChatGPT sign in belongs to another attempt" }
        return Identity(requireNotNull(claims.text("sub")) { "The ChatGPT sign in has no account" }, claims.text("email"))
    }

    fun parse(text: String): JsonObject = json.parseToJsonElement(text).jsonObject

    fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

    fun errorCode(body: String): String? = runCatching {
        val value = parse(body)
        when (val error: JsonElement? = value["error"]) {
            is JsonObject -> error.text("code")
            is JsonPrimitive -> error.contentOrNull
            else -> null
        }
    }.getOrNull()
}
