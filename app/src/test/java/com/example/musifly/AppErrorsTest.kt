package com.example.musifly

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class AppErrorsTest {

    @Test
    fun maps429ToRateLimitMessage() {
        val error = AppErrors.HttpStatusException(429, "Too Many Requests")
        assertEquals(429, AppErrors.httpCode(error))
        assertTrue(AppErrors.isRateLimited(error))
        assertEquals(AppErrors.MSG_RATE_LIMITED, AppErrors.friendlyMessage(error))
    }

    @Test
    fun maps401ToExpiredSessionMessage() {
        val error = AppErrors.HttpStatusException(401, "Unauthorized")
        assertEquals(401, AppErrors.httpCode(error))
        assertTrue(AppErrors.isUnauthorized(error))
        assertEquals(AppErrors.MSG_UNAUTHORIZED, AppErrors.friendlyMessage(error))
    }

    @Test
    fun mapsServerAndNotFoundStatuses() {
        assertEquals(AppErrors.MSG_SERVER, AppErrors.friendlyMessage(AppErrors.HttpStatusException(503, "down")))
        assertEquals(AppErrors.MSG_NOT_FOUND, AppErrors.friendlyMessage(AppErrors.HttpStatusException(404, "missing")))
        assertEquals(AppErrors.MSG_FORBIDDEN, AppErrors.friendlyMessage(AppErrors.HttpStatusException(403, "denied")))
    }

    @Test
    fun classifiesNestedStatusInCauseChain() {
        val nested = IllegalStateException("wrapped", AppErrors.HttpStatusException(429, "slow down"))
        assertEquals(429, AppErrors.httpCode(nested))
        assertEquals(AppErrors.MSG_RATE_LIMITED, AppErrors.friendlyMessage(nested))
    }

    @Test
    fun mapsTimeoutAndOfflineExceptions() {
        assertEquals(AppErrors.MSG_TIMEOUT, AppErrors.friendlyMessage(SocketTimeoutException("timeout")))
        assertTrue(AppErrors.isTimeout(SocketTimeoutException()))
        assertEquals(AppErrors.MSG_OFFLINE, AppErrors.friendlyMessage(UnknownHostException("api.spotify.com")))
        assertEquals(AppErrors.MSG_OFFLINE, AppErrors.friendlyMessage(ConnectException("failed to connect")))
        assertEquals(AppErrors.MSG_OFFLINE, AppErrors.friendlyMessage(IOException("Unable to resolve host \"api.spotify.com\"")))
        assertTrue(AppErrors.isOffline(UnknownHostException("api.spotify.com")))
    }

    @Test
    fun keepsDomainMessagesAndUsesFallbackForBlankErrors() {
        assertEquals("Enter a track title.", AppErrors.friendlyMessage(IllegalArgumentException("Enter a track title.")))
        assertEquals("Custom fallback", AppErrors.friendlyMessage(RuntimeException(), "Custom fallback"))
        assertFalse(AppErrors.isRateLimited(IllegalStateException("nope")))
    }
}
