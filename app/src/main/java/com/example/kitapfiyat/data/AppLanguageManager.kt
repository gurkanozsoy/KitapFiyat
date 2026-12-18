package com.example.kitapfiyat.data

import android.content.Context
import android.content.res.Configuration
import androidx.core.content.edit
import java.util.Locale

object AppLanguageManager {
    private const val PREFS_NAME = "kitap_fiyat_prefs"
    private const val KEY_APP_LANGUAGE = "app_language"

    const val LANG_SYSTEM = ""
    const val LANG_TURKISH = "tr"
    const val LANG_ENGLISH = "en"

    fun getSavedLanguage(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_APP_LANGUAGE, LANG_SYSTEM).orEmpty()
        return if (raw == LANG_TURKISH || raw == LANG_ENGLISH) raw else LANG_SYSTEM
    }

    fun setLanguage(context: Context, languageCode: String) {
        val sanitized = if (languageCode == LANG_TURKISH || languageCode == LANG_ENGLISH) {
            languageCode
        } else {
            LANG_SYSTEM
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putString(KEY_APP_LANGUAGE, sanitized) }
    }

    fun wrapContext(base: Context): Context {
        val code = getSavedLanguage(base)
        if (code == LANG_SYSTEM) return base

        val locale = Locale.forLanguageTag(code)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        return base.createConfigurationContext(config)
    }

    fun getActiveLocale(context: Context): Locale {
        return when (getSavedLanguage(context)) {
            LANG_TURKISH -> Locale.forLanguageTag("tr-TR")
            LANG_ENGLISH -> Locale.US
            else -> context.resources.configuration.locales.get(0) ?: Locale.getDefault()
        }
    }
}
