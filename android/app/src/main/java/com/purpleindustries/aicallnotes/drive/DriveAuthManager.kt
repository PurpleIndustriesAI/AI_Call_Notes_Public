package com.purpleindustries.aicallnotes.drive

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.purpleindustries.aicallnotes.BuildConfig
import com.purpleindustries.aicallnotes.security.ObjectVault
import com.purpleindustries.aicallnotes.security.SecretVault
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import net.openid.appauth.AuthState
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues

class DriveAuthManager(private val context: Context) {
    private val authFile = File(context.noBackupFilesDir, "drive/auth-state.acn")
    private val vault = ObjectVault(SecretVault())
    private val configuration = AuthorizationServiceConfiguration(
        Uri.parse("https://accounts.google.com/o/oauth2/v2/auth"),
        Uri.parse("https://oauth2.googleapis.com/token"),
    )

    val configured: Boolean get() = BuildConfig.GOOGLE_OAUTH_CLIENT_ID.isNotBlank()

    fun isConnected(): Boolean = load()?.isAuthorized == true

    fun authorizationIntent(): Intent {
        check(configured) { "A Google Android OAuth client ID is required" }
        val request = AuthorizationRequest.Builder(
            configuration,
            BuildConfig.GOOGLE_OAUTH_CLIENT_ID,
            ResponseTypeValues.CODE,
            Uri.parse("${BuildConfig.APPLICATION_ID}:/oauth"),
        ).setScope(DRIVE_FILE_SCOPE).build()
        val service = AuthorizationService(context)
        return try {
            service.getAuthorizationRequestIntent(request)
        } finally {
            service.dispose()
        }
    }

    fun handleRedirect(intent: Intent, callback: (Boolean, String) -> Unit) {
        val response = AuthorizationResponse.fromIntent(intent)
        val error = AuthorizationException.fromIntent(intent)
        val existing = load() ?: AuthState(configuration)
        existing.update(response, error)
        if (response == null) {
            callback(false, "Google authorization was not completed")
            return
        }
        val service = AuthorizationService(context)
        service.performTokenRequest(response.createTokenExchangeRequest()) { token, tokenError ->
            existing.update(token, tokenError)
            if (token != null && tokenError == null) {
                save(existing)
                callback(true, "Google Drive connected with drive.file access only")
            } else {
                callback(false, "Google token exchange failed; no connection was saved")
            }
            service.dispose()
        }
    }

    suspend fun freshAccessToken(): String = suspendCancellableCoroutine { continuation ->
        val state = load()
        if (state == null || !state.isAuthorized) {
            continuation.resumeWithException(IllegalStateException("Google Drive is not connected"))
            return@suspendCancellableCoroutine
        }
        val service = AuthorizationService(context)
        continuation.invokeOnCancellation { service.dispose() }
        state.performActionWithFreshTokens(service) { access, _, error ->
            service.dispose()
            when {
                !access.isNullOrBlank() && error == null -> continuation.resume(access)
                else -> continuation.resumeWithException(IllegalStateException("Google access token is unavailable; reconnect Drive"))
            }
        }
    }

    fun disconnect() {
        authFile.delete()
    }

    private fun save(state: AuthState) {
        vault.encryptBytes(state.jsonSerializeString().toByteArray(), authFile, AUTH_AAD)
    }

    private fun load(): AuthState? {
        if (!authFile.isFile) return null
        return runCatching {
            AuthState.jsonDeserialize(vault.decryptBytes(authFile, AUTH_AAD).decodeToString())
        }.getOrNull()
    }

    companion object {
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        private const val AUTH_AAD = "ai-call-notes/drive-auth/v1"
    }
}
