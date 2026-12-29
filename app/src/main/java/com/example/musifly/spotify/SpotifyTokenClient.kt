package com.example.musifly.spotify

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.example.musifly.AppErrors
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Parameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/** Public-client PKCE flow. A Spotify client secret is never used or bundled in this Android app. */
class SpotifyTokenClient(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val httpClient = HttpClient(OkHttp) {
        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
            connectTimeoutMillis = 10_000
            socketTimeoutMillis = 15_000
        }
    }

    fun close() {
        runCatching { httpClient.close() }
    }

    fun startAuthorization(clientId: String) {
        require(clientId.isNotBlank()) { "Enter your Spotify Client ID first." }
        val verifier = randomUrlSafe(64)
        val state = randomUrlSafe(32)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
        preferences.edit()
            .putString(KEY_VERIFIER, verifier)
            .putString(KEY_STATE, state)
            .apply()

        val authorizationUri = Uri.parse(AUTHORIZE_URL).buildUpon()
            .appendQueryParameter("client_id", clientId.trim())
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .build()
        try {
            appContext.startActivity(
                Intent(Intent.ACTION_VIEW, authorizationUri)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (notFound: ActivityNotFoundException) {
            throw IllegalStateException(
                "No browser is available to open Spotify sign-in. Install a browser and try again.",
                notFound
            )
        } catch (security: SecurityException) {
            throw IllegalStateException("Could not open Spotify sign-in on this device.", security)
        }
    }

    suspend fun exchangeRedirect(uri: Uri, clientId: String): String = withContext(Dispatchers.IO) {
        performExchange(uri, clientId)
    }

    private suspend fun performExchange(uri: Uri, clientId: String): String {
        require(uri.scheme == "musifly" && uri.host == "spotify-callback") {
            "This is not a Spotify sign-in callback."
        }
        val savedState = preferences.getString(KEY_STATE, null)
        val verifier = preferences.getString(KEY_VERIFIER, null)
        preferences.edit().remove(KEY_STATE).remove(KEY_VERIFIER).apply()
        require(savedState != null && savedState == uri.getQueryParameter("state")) {
            "Spotify sign-in state did not match. Please try again."
        }
        uri.getQueryParameter("error")?.let { error ->
            error("Spotify sign-in was not completed: $error")
        }
        val code = requireNotNull(uri.getQueryParameter("code")) { "Spotify did not return an authorization code." }
        require(!verifier.isNullOrBlank()) { "The PKCE verifier is missing. Please try signing in again." }

        val response = httpClient.submitForm(
            url = TOKEN_URL,
            formParameters = Parameters.build {
                append("grant_type", "authorization_code")
                append("code", code)
                append("redirect_uri", REDIRECT_URI)
                append("client_id", clientId.trim())
                append("code_verifier", verifier)
            }
        )
        val responseText = response.bodyAsText()
        val status = response.status.value
        if (status !in 200..299) {
            val errorMessage = runCatching {
                JSONObject(responseText).optString("error_description")
                    .ifBlank { JSONObject(responseText).optString("error") }
            }.getOrNull().orEmpty().takeIf(String::isNotBlank)
            val detail = errorMessage?.let { ": $it" } ?: " (HTTP $status)"
            throw AppErrors.HttpStatusException(
                statusCode = status,
                message = "Spotify token request failed$detail."
            )
        }
        // Token payloads are untrusted JSON; never let a malformed body crash the callback flow.
        val token = runCatching {
            JSONObject(responseText).optString("access_token")
        }.getOrNull().orEmpty()
        if (token.isBlank()) {
            throw IllegalStateException("Spotify did not return an access token. Please sign in again.")
        }
        return token
    }

    private fun randomUrlSafe(byteCount: Int): String {
        val bytes = ByteArray(byteCount).also(SecureRandom()::nextBytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    companion object {
        const val REDIRECT_URI = "musifly://spotify-callback"
        private const val AUTHORIZE_URL = "https://accounts.spotify.com/authorize"
        private const val TOKEN_URL = "https://accounts.spotify.com/api/token"
        private const val SCOPES = "playlist-read-private playlist-read-collaborative"
        private const val PREFERENCES = "spotify_oauth"
        private const val KEY_VERIFIER = "pkce_verifier"
        private const val KEY_STATE = "oauth_state"
    }
}
