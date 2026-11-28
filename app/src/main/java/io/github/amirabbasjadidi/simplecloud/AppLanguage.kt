package io.github.amirabbasjadidi.simplecloud

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import androidx.core.content.edit
import java.util.Locale

/**
 * The UI language: Persian unless the user picks English in Settings, whatever the phone's language.
 * Applied by wrapping each Activity's and the Application's base context.
 */
object AppLanguage {
    const val PERSIAN = "fa"
    const val ENGLISH = "en"
    private const val KEY = "language"

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun get(context: Context): String = prefs(context).getString(KEY, PERSIAN) ?: PERSIAN

    // shortcut: the Application context keeps the old language until the process restarts; fine while
    // only activities show text. Revisit when notifications (uploads) need it.
    fun set(activity: Activity, language: String) {
        prefs(activity).edit { putString(KEY, language) }
        activity.recreate()
    }

    fun wrap(base: Context): Context {
        val locale = Locale.forLanguageTag(get(base))
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration).apply { setLocale(locale) }
        return base.createConfigurationContext(config)
    }
}
