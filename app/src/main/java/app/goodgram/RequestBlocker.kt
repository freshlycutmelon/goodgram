package app.goodgram

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * Blocks requests that exist only to report what you do, not to load content.
 * Kept deliberately small: if a rule ever causes login or security prompts, delete it.
 */
object RequestBlocker {

    /** Whole hosts that only serve tracking scripts or pixels. */
    private val blockedHosts = listOf(
        "connect.facebook.net",
        "pixel.facebook.com",
        "www.google-analytics.com",
        "www.googletagmanager.com",
    )

    /** Path fragments on Instagram/Facebook hosts that are logging endpoints. */
    private val blockedPathParts = listOf(
        "/logging_client_events",
        "/ajax/bz",
        "/ajax/logging/",
        "/logging/falco",
    )

    fun shouldBlock(host: String?, path: String?): Boolean {
        if (host == null) return false
        if (blockedHosts.any { host == it || host.endsWith(".$it") }) return true
        if (host == "www.facebook.com" && path == "/tr") return true
        if (path != null && blockedPathParts.any { path.contains(it) }) return true
        return false
    }

    fun emptyResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), ByteArrayInputStream(ByteArray(0)))
}
