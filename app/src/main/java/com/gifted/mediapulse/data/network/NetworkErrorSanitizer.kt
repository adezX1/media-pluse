package com.gifted.mediapulse.data.network

import java.io.EOFException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.ProtocolException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

object NetworkErrorSanitizer {

    private val URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    private val IP_REGEX = Regex("""\b\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?\b""")
    private val HOST_KEYWORDS = listOf(
        "mcow",
        "gifted.eu.cc",
        "giftedtech",
        "tikwm",
        "github",
        "githubusercontent",
        "googlevideo",
        "ytimg",
        "youtube.com",
        "youtu.be",
        "unable to resolve host",
        "no address associated with hostname",
        "failed to connect to",
        "java.net.",
        "javax.net.",
        "okhttp3.",
        "androidx.media3.",
        "/api/",
    )

    fun isConnectivityFailure(error: Throwable?): Boolean {
        if (error == null) return false
        return generateSequence(error) { it.cause }
            .take(8)
            .any { cause ->
                val msg = cause.message.orEmpty().lowercase()
                cause is UnknownHostException ||
                    cause is NoRouteToHostException ||
                    msg.contains("unable to resolve host") ||
                    msg.contains("no address associated with hostname") ||
                    msg.contains("network is unreachable") ||
                    msg.contains("enetunreach") ||
                    msg.contains("ehostunreach") ||
                    msg.contains("software caused connection abort") ||
                    msg.contains("connection reset") ||
                    msg.contains("network changed") ||
                    msg.contains("internet")
            }
    }

    fun userFriendlyMessage(
        error: Throwable?,
        fallback: String,
        isOffline: Boolean = false,
    ): String {
        if (isOffline) {
            return "No internet connection. Check your Wi-Fi or mobile data and try again."
        }
        if (error == null) return sanitizeRawMessage(null, fallback, isOffline = false)

        val chain = generateSequence(error) { it.cause }.take(8).toList()
        for (cause in chain) {
            val msg = cause.message.orEmpty().lowercase()
            when {
                cause is UnknownHostException ||
                    msg.contains("unable to resolve host") ||
                    msg.contains("no address associated with hostname") ||
                    msg.contains("network is unreachable") ||
                    msg.contains("enetunreach") ||
                    msg.contains("ehostunreach") -> {
                    return "No internet connection. Check your Wi-Fi or mobile data and try again."
                }

                cause is SocketTimeoutException ||
                    cause is InterruptedIOException ||
                    msg.contains("timed out") ||
                    msg.contains("timeout") -> {
                    return "Connection timed out. Please check your internet and try again."
                }

                cause is SSLException ||
                    msg.contains("ssl") ||
                    msg.contains("handshake") ||
                    msg.contains("cert") -> {
                    return "Secure connection was interrupted. Check your network and try again."
                }

                cause is ConnectException ||
                    cause is NoRouteToHostException ||
                    msg.contains("failed to connect") ||
                    msg.contains("connection refused") -> {
                    return "Service is temporarily unreachable. Please check your connection and try again."
                }

                cause is SocketException ||
                    cause is EOFException ||
                    cause is ProtocolException ||
                    msg.contains("connection reset") ||
                    msg.contains("connection abort") ||
                    msg.contains("broken pipe") ||
                    msg.contains("unexpected end of stream") ||
                    msg.contains("stream was reset") -> {
                    return "Internet connection dropped during transfer. Reconnect and tap retry."
                }
            }
        }

        return sanitizeRawMessage(error.message, fallback, isOffline = false)
    }

    fun sanitizeRawMessage(
        raw: String?,
        fallback: String,
        isOffline: Boolean = false,
    ): String {
        if (isOffline) {
            return "No internet connection. Check your Wi-Fi or mobile data and try again."
        }
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank()) return fallback

        val lower = clean.lowercase()
        return when {
            lower.contains("unable to resolve host") ||
                lower.contains("no address associated with hostname") ||
                lower.contains("network is unreachable") -> {
                "No internet connection. Check your Wi-Fi or mobile data and try again."
            }

            lower.contains("timed out") || lower.contains("timeout") -> {
                "Connection timed out. Please check your internet and try again."
            }

            lower.contains("failed to connect") || lower.contains("connection refused") -> {
                "Service is temporarily unreachable. Please check your connection and try again."
            }

            lower.contains("connection reset") ||
                lower.contains("connection abort") ||
                lower.contains("unexpected end of stream") ||
                lower.contains("broken pipe") -> {
                "Internet connection dropped during transfer. Reconnect and tap retry."
            }

            lower == "source error" ||
                lower.contains("decoder init failed") ||
                lower.contains("unexpected runtime error") -> {
                fallback
            }

            URL_REGEX.containsMatchIn(clean) ||
                IP_REGEX.containsMatchIn(clean) ||
                HOST_KEYWORDS.any { lower.contains(it) } -> {
                fallback
            }

            else -> clean
        }
    }
}
