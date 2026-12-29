package com.example.musifly

import io.ktor.client.plugins.ResponseException as KtorResponseException
import retrofit2.HttpException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Maps low-level networking/auth failures into short, user-facing messages.
 *
 * Kept free of Android dependencies so it can be unit tested on the JVM.
 */
object AppErrors {
    const val MSG_RATE_LIMITED =
        "Spotify is rate-limiting requests right now (HTTP 429). Wait a minute, then try again."
    const val MSG_UNAUTHORIZED =
        "Your Spotify session has expired (HTTP 401). Sign in again to continue."
    const val MSG_OFFLINE =
        "You appear to be offline. Check your network connection and try again."
    const val MSG_TIMEOUT =
        "The connection timed out. Check your network and try again."
    const val MSG_SERVER =
        "The service is temporarily unavailable (server error). Please try again shortly."
    const val MSG_NOT_FOUND =
        "The requested track or playlist could not be found."
    const val MSG_FORBIDDEN =
        "This content is not available for your account (access denied)."
    const val MSG_GENERIC =
        "Something went wrong. Please try again."

    /** Thrown by clients that already know the HTTP status but do not use Retrofit/Ktor exceptions. */
    class HttpStatusException(val statusCode: Int, message: String, cause: Throwable? = null) :
        Exception(message, cause)

    /** Extracts an HTTP status code from Retrofit/Ktor/http exceptions in the cause chain. */
    fun httpCode(error: Throwable): Int? {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 10) {
            Regex("(?i)(?:HTTP\\s*|response code:?\\s*)(\\d{3})")
                .find(current.message.orEmpty())?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
            when (current) {
                is HttpStatusException -> return current.statusCode
                is HttpException -> return current.code()
                is KtorResponseException -> return current.response.status.value
            }
            current = current.cause
            depth++
        }
        return null
    }

    fun isRateLimited(error: Throwable): Boolean = httpCode(error) == 429

    fun isUnauthorized(error: Throwable): Boolean = httpCode(error) == 401

    fun isTimeout(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 10) {
            if (current is SocketTimeoutException) return true
            val name = current.javaClass.simpleName
            if (name.contains("Timeout", ignoreCase = true)) return true
            current = current.cause
            depth++
        }
        return false
    }

    fun isOffline(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 10) {
            if (current is UnknownHostException ||
                current is ConnectException ||
                current is NoRouteToHostException
            ) return true
            if (current is IOException) {
                val message = current.message.orEmpty().lowercase()
                if (message.contains("unable to resolve host") ||
                    message.contains("failed to connect") ||
                    message.contains("network is unreachable") ||
                    message.contains("no route to host") ||
                    message.contains("connection refused") ||
                    message.contains("offline")
                ) return true
            }
            current = current.cause
            depth++
        }
        return false
    }

    /**
     * Returns a banner-ready message. HTTP 429, 401 and offline/timeout failures get
     * dedicated copy; other errors fall back to their own message when non-blank.
     */
    fun friendlyMessage(error: Throwable, fallback: String = MSG_GENERIC): String {
        val code = httpCode(error)
        if (code != null) {
            return when {
                code == 429 -> MSG_RATE_LIMITED
                code == 401 -> MSG_UNAUTHORIZED
                code == 403 -> MSG_FORBIDDEN
                code == 404 -> MSG_NOT_FOUND
                code in 500..599 -> MSG_SERVER
                else -> error.message?.takeIf { it.isNotBlank() } ?: fallback
            }
        }
        if (isTimeout(error)) return MSG_TIMEOUT
        if (isOffline(error)) return MSG_OFFLINE
        return error.message?.takeIf { it.isNotBlank() } ?: fallback
    }
}
