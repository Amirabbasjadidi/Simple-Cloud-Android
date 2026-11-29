package io.github.amirabbasjadidi.simplecloud.api

import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap

/** The server's English error messages in the app's language, from the server's own catalog (GET /api/i18n/fa). */
object ServerText {
    private val catalogs = ConcurrentHashMap<HttpUrl, Map<String, String>>()

    /** Blocking (fetches the catalog once per server). Unknown messages, or no catalog, stay as they are. */
    fun translate(server: HttpUrl, message: String, language: String): String {
        if (language == "en") return message
        val catalog = catalogs[server]
            ?: runCatching { ApiClient(server).translations(language) }.getOrNull()?.also { catalogs[server] = it }
        return catalog?.get(message) ?: message
    }
}
