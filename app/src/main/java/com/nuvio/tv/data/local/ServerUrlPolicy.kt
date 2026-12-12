package com.nuvio.tv.data.local

import java.net.URI

/**
 * URL normalization for backend/discovery addresses.
 *
 * A backend host without a scheme (api.nuvio.tv) breaks the Supabase client
 * and QR/code login polling then reports "no internet connection" even though
 * the QR code itself was generated. Every stored or configured URL therefore
 * goes through here on every read, and anything unusable falls back to the
 * official backend instead of being handed to the network layer.
 */
internal object ServerUrlPolicy {

    const val OFFICIAL_BACKEND_URL = "https://api.nuvio.tv"

    /** Normalized URL, or null when [value] is blank or not a usable http(s) URL. */
    fun normalizeOrNull(value: String?): String? {
        val trimmed = value?.trim()?.trimEnd('/') ?: return null
        if (trimmed.isBlank() || trimmed.any { it.isWhitespace() }) return null
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null
        val host = uri.host?.lowercase() ?: return null
        if (host != "localhost" && !host.contains('.')) return null
        val port = if (uri.port > 0) ":${uri.port}" else ""
        val path = uri.path.orEmpty().trimEnd('/')
        return "$scheme://$host$port$path"
    }

    /** Normalized URL, or [fallback] when [value] is blank/invalid. */
    fun normalize(value: String?, fallback: String = OFFICIAL_BACKEND_URL): String =
        normalizeOrNull(value) ?: fallback
}
