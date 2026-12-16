package io.github.amirabbasjadidi.simplecloud.admin

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit
import io.github.amirabbasjadidi.simplecloud.AppSettings
import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * The admin screens use the web admin page's own English words, shown in Persian through the server's
 * catalog (GET /api/i18n/fa), exactly as the website does: same terms, and new event names or
 * messages translate without an app update. Kept on the phone so it shows at once next time.
 */
object Catalog {
    private val SERIALIZER = MapSerializer(String.serializer(), String.serializer())
    private val map = mutableStateOf<Map<String, String>>(emptyMap())
    private var persian = true

    private fun prefs(context: Context) = context.getSharedPreferences("catalog", Context.MODE_PRIVATE)

    /** At activity start (the activity restarts when the language changes). */
    fun load(context: Context) {
        persian = AppSettings.language(context) == AppSettings.PERSIAN
        if (map.value.isEmpty()) {
            map.value = prefs(context).getString("fa", null)
                ?.let { runCatching { ApiClient.json.decodeFromString(SERIALIZER, it) }.getOrNull() }.orEmpty()
        }
    }

    /** Fetches the server's current catalog; offline keeps the stored one. */
    suspend fun refresh(context: Context, server: String) = withContext(Dispatchers.IO) {
        val fresh = runCatching { ApiClient(server.toHttpUrl()).translations(AppSettings.PERSIAN) }.getOrNull() ?: return@withContext
        if (fresh.isEmpty()) return@withContext
        map.value = fresh
        prefs(context).edit { putString("fa", ApiClient.json.encodeToString(SERIALIZER, fresh)) }
    }

    /** [english] in the UI language, with {name} placeholders filled. Unknown text stays English, like the web. */
    fun t(english: String, vararg args: Pair<String, Any?>): String {
        var text = if (persian) map.value[english] ?: english else english
        for ((k, v) in args) text = text.replace("{$k}", v.toString())
        return text
    }
}

/** Shorthand for [Catalog.t]. */
fun t(english: String, vararg args: Pair<String, Any?>) = Catalog.t(english, *args)
