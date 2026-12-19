package com.gifted.mediapulse

import com.gifted.mediapulse.data.network.NetworkErrorSanitizer
import java.io.EOFException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkErrorSanitizerTest {

    private val sensitiveTokens = listOf(
        "mcow",
        "gifted.eu.cc",
        "giftedtech",
        "tikwm",
        "github.com",
        "githubusercontent",
        "https://",
        "http://",
        "/api/",
        "192.168.",
    )

    private fun assertNoSensitiveLeak(message: String) {
        val lower = message.lowercase()
        sensitiveTokens.forEach { token ->
            assertFalse(
                "Sanitized message leaked '$token': $message",
                lower.contains(token),
            )
        }
    }

    @Test
    fun `hides DNS hostname resolution failure from API host`() {
        val error = UnknownHostException(
            "Unable to resolve host \"mcow.gifted.eu.cc\": No address associated with hostname",
        )
        val message = NetworkErrorSanitizer.userFriendlyMessage(
            error = error,
            fallback = "Search could not be completed.",
        )

        assertNoSensitiveLeak(message)
        assertTrue(message.contains("No internet connection", ignoreCase = true))
        assertTrue(NetworkErrorSanitizer.isConnectivityFailure(error))
    }

    @Test
    fun `walks nested cause chain to mask hidden URL and hostname`() {
        val root = UnknownHostException("Unable to resolve host \"www.tikwm.com\": No address associated with hostname")
        val wrapped = RuntimeException("Request to https://www.tikwm.com/api/ failed", root)

        val message = NetworkErrorSanitizer.userFriendlyMessage(
            error = wrapped,
            fallback = "Could not load post.",
        )

        assertNoSensitiveLeak(message)
        assertTrue(message.contains("No internet connection", ignoreCase = true))
    }

    @Test
    fun `maps socket timeout, connect failure, SSL, and mid-transfer drop safely`() {
        val timeout = NetworkErrorSanitizer.userFriendlyMessage(
            error = SocketTimeoutException("failed to connect to mcow.gifted.eu.cc/1.2.3.4 after 15000ms"),
            fallback = "Fallback",
        )
        val refused = NetworkErrorSanitizer.userFriendlyMessage(
            error = ConnectException("Failed to connect to api.github.com/140.82.121.6:443"),
            fallback = "Fallback",
        )
        val ssl = NetworkErrorSanitizer.userFriendlyMessage(
            error = SSLException("SSL handshake aborted for https://mcow.gifted.eu.cc/api/yta"),
            fallback = "Fallback",
        )
        val eof = NetworkErrorSanitizer.userFriendlyMessage(
            error = EOFException("unexpected end of stream on https://www.tikwm.com"),
            fallback = "Fallback",
        )
        val reset = NetworkErrorSanitizer.userFriendlyMessage(
            error = SocketException("Connection reset while reading https://raw.githubusercontent.com/mauricegift/mediapulse/main/update.json"),
            fallback = "Fallback",
        )

        listOf(timeout, refused, ssl, eof, reset).forEach { msg ->
            assertNoSensitiveLeak(msg)
        }
        assertTrue(timeout.contains("timed out", ignoreCase = true))
        assertTrue(refused.contains("unreachable", ignoreCase = true))
        assertTrue(ssl.contains("Secure connection", ignoreCase = true))
        assertTrue(eof.contains("dropped", ignoreCase = true))
        assertTrue(reset.contains("dropped", ignoreCase = true))
    }

    @Test
    fun `offline flag overrides generic failure with friendly offline guidance`() {
        val message = NetworkErrorSanitizer.userFriendlyMessage(
            error = IllegalStateException("https://mcow.gifted.eu.cc/api/yts?query=hello failed"),
            fallback = "Could not load tracks.",
            isOffline = true,
        )

        assertNoSensitiveLeak(message)
        assertTrue(message.contains("No internet connection", ignoreCase = true))
    }

    @Test
    fun `raw message containing urls or IP addresses falls back cleanly`() {
        val fallback = "Unable to complete request. Please try again."

        val withUrl = NetworkErrorSanitizer.sanitizeRawMessage(
            raw = "Backend error from https://mcow.gifted.eu.cc/api/yta?url=xyz",
            fallback = fallback,
        )
        val withIp = NetworkErrorSanitizer.sanitizeRawMessage(
            raw = "Upstream 104.21.45.12:443 returned invalid payload",
            fallback = fallback,
        )
        val safeMsg = NetworkErrorSanitizer.sanitizeRawMessage(
            raw = "No matching tracks found for that search.",
            fallback = fallback,
        )
        val sourceErrorMsg = NetworkErrorSanitizer.sanitizeRawMessage(
            raw = "Source error",
            fallback = fallback,
        )

        assertNoSensitiveLeak(withUrl)
        assertNoSensitiveLeak(withIp)
        assertTrue(withUrl == fallback)
        assertTrue(withIp == fallback)
        assertTrue(safeMsg == "No matching tracks found for that search.")
        assertTrue(sourceErrorMsg == fallback)
    }
}
