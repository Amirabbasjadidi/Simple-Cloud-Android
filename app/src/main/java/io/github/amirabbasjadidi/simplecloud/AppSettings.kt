package io.github.amirabbasjadidi.simplecloud

import android.app.Activity
import android.app.Application
import android.content.res.Resources
import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit
import java.util.Locale

/**
 * The app's own language and theme, applied by wrapping each Activity's and the Application's base
 * context: Persian unless the user picks English, whatever the phone's language; light/dark following
 * the system unless the user picks one. Because the theme goes into the Configuration, Compose's
 * isSystemInDarkTheme(), the values-night window background and the system-bar icons all follow it.
 */
object AppSettings {
    const val PERSIAN = "fa"
    const val ENGLISH = "en"

    enum class Theme { SYSTEM, DARK, LIGHT }

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun language(context: Context): String = prefs(context).getString("language", PERSIAN) ?: PERSIAN

    private var grid: MutableState<Boolean>? = null

    /** The file list's view, like the web's «شبکه‌ای / فهرستی» (grid by default, as on the web); shared by every folder. */
    fun gridView(context: Context): MutableState<Boolean> =
        grid ?: mutableStateOf(prefs(context).getBoolean("grid", true)).also { grid = it }

    fun setGridView(context: Context, on: Boolean) {
        gridView(context).value = on
        prefs(context).edit { putBoolean("grid", on) }
    }

    fun theme(context: Context): Theme =
        runCatching { Theme.valueOf(prefs(context).getString("theme", null)!!) }.getOrDefault(Theme.SYSTEM)

    fun setLanguage(activity: Activity, language: String) {
        prefs(activity).edit { putString("language", language) }
        refresh(activity.application)
        activity.recreate()
    }

    fun setTheme(activity: Activity, theme: Theme) {
        prefs(activity).edit { putString("theme", theme.name) }
        refresh(activity.application)
        activity.recreate()
    }

    /**
     * Resources for the Application context after a change (SimpleCloudApp returns them): it was wrapped once,
     * at process start, and texts built from it (messages in view models, error texts) must follow too.
     */
    @Volatile var appResources: Resources? = null
        private set

    private fun refresh(app: Application) {
        appResources = wrap(app).resources
    }

    fun wrap(base: Context): Context {
        val locale = Locale.forLanguageTag(language(base))
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration).apply {
            setLocale(locale)
            val night = when (theme(base)) {
                Theme.SYSTEM -> null
                Theme.DARK -> Configuration.UI_MODE_NIGHT_YES
                Theme.LIGHT -> Configuration.UI_MODE_NIGHT_NO
            }
            if (night != null) uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        }
        return base.createConfigurationContext(config)
    }
}
