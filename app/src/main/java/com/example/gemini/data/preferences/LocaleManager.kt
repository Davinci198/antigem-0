package com.example.gemini.data.preferences

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * The language the app is drawn in.
 *
 * Android already picks the best `values-*` folder from the system language; this adds the one
 * thing the system cannot do for a user whose phone is in another language: a per-app choice.
 * An empty tag means "follow the system", which is the default and the least surprising state.
 */
object LocaleManager {

    private const val PREFS = "app_locale"
    private const val KEY = "language"

    /** "", "en" or "ro". */
    fun current(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()

    fun set(context: Context, tag: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, tag).apply()
    }

    /** Wraps [base] with the chosen locale, so every resource lookup in the activity uses it. */
    fun wrap(base: Context): Context {
        val tag = current(base)
        if (tag.isBlank()) return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(locale)
        return base.createConfigurationContext(configuration)
    }
}
