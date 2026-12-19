package de.tiktak.grocman.core.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The address of the user's own GrocMan server (A01.1), normalised: scheme and host in lower case, no trailing slash,
 * no user info, query or fragment. A server behind a reverse proxy may have a path (`https://example.org/grocman`).
 * Without a scheme `https://` is assumed.
 */
@ConsistentCopyVisibility
data class ServerAddress private constructor(private val url: HttpUrl) {

    /** The normalised address as the user sees it, e.g. `https://grocman.example.org`. */
    val value: String = url.toString().trimEnd('/')

    /** Whether the connection is encrypted; plain HTTP is allowed for home networks but gets a note. */
    val isSecure: Boolean = url.isHttps

    /** Base URL for the API client: always ends with a slash, so that relative paths stay below the server's path. */
    val baseUrl: String = "$value/"

    override fun toString(): String = value

    companion object {
        private const val HTTPS = "https://"
        private val SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")

        /** The normalised address, or `null` when [input] is no usable http(s) address. */
        fun parse(input: String): ServerAddress? {
            val trimmed = input.trim()
            if (trimmed.isEmpty() || trimmed.any(Char::isWhitespace)) {
                return null
            }
            val withScheme = if (SCHEME.containsMatchIn(trimmed)) trimmed else HTTPS + trimmed
            val url = withScheme.toHttpUrlOrNull() ?: return null
            if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.query != null || url.fragment != null) {
                return null
            }
            return ServerAddress(url.newBuilder().encodedPath(normalisedPath(url)).build())
        }

        private fun normalisedPath(url: HttpUrl): String = "/" + url.encodedPathSegments.filter(String::isNotEmpty)
            .joinToString("/")
    }
}
