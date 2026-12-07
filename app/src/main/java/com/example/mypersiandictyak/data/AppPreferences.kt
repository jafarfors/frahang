package com.example.mypersiandictyak.data

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

// Язык интерфейса: английский, русский, персидский (справа налево)
enum class TranslationLanguage(val tag: String) { EN("en"), RU("ru"), FA("fa") }

// Локальные настройки: язык и флаг "remember me"
class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

    var rememberMe: Boolean
        get() = prefs.getBoolean(KEY_REMEMBER, true)
        set(value) = prefs.edit().putBoolean(KEY_REMEMBER, value).apply()

    var onboardingSeen: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING, value).apply()

    companion object {
        private const val KEY_REMEMBER = "remember_me"
        private const val KEY_ONBOARDING = "onboarding_seen"

        // Язык интерфейса = язык перевода слов. Хранит AppCompat, переживает перезапуск.
        fun currentLanguage(): TranslationLanguage {
            val tag = AppCompatDelegate.getApplicationLocales()[0]?.language
                ?: java.util.Locale.getDefault().language
            return when (tag) { "ru" -> TranslationLanguage.RU; "fa" -> TranslationLanguage.FA; else -> TranslationLanguage.EN }
        }

        fun setLanguage(lang: TranslationLanguage) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang.tag))
        }
    }
}
