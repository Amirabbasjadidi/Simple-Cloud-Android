package io.github.amirabbasjadidi.simplecloud.auth

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/** Parsing and checks for pairing input: the QR link, the typed server address and code (docs/api.md §1). */
object Pairing {
    private const val CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val CODE_LENGTH = 10

    /**
     * The website's QR code: simplecloud://pair?server=<url-encoded base URL>&code=<code>, or
     * simplecloud-admin://… for the admin app ([admin], docs/api.md §9).
     */
    data class Link(val server: String, val code: String, val admin: Boolean = false)

    fun parseLink(text: String): Link? {
        val uri = runCatching { URI(text.trim()) }.getOrNull() ?: return null
        val admin = when (uri.scheme?.lowercase(Locale.ROOT)) {
            "simplecloud" -> false
            "simplecloud-admin" -> true
            else -> return null
        }
        if (uri.host != "pair") return null
        val params = uri.rawQuery.orEmpty().split('&').mapNotNull { part ->
            val (k, v) = part.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
            k to URLDecoder.decode(v, "UTF-8")
        }.toMap()
        return Link(params["server"] ?: return null, params["code"] ?: return null, admin)
    }

    /**
     * What the server compares: upper case, alphabet characters only (dashes and spaces dropped).
     * Persian/Arabic digits typed on a Persian keyboard count as their Latin digits.
     */
    fun normalizeCode(input: String): String = input
        .map { if (it.isDigit()) Character.forDigit(Character.digit(it, 10), 10) else it }
        .joinToString("")
        .uppercase(Locale.ROOT)
        .filter { it in CODE_ALPHABET }

    /** "cloud.lan" → http://cloud.lan/ . Only http(s); the server has no path prefix. Null = not an address. */
    fun serverUrl(input: String): HttpUrl? {
        val text = input.trim()
        if (text.isEmpty()) return null
        val url = (if ("://" in text) text else "http://$text").toHttpUrlOrNull() ?: return null
        return url.newBuilder().encodedPath("/").query(null).fragment(null).build()
    }
}
