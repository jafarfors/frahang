package com.example.mypersiandictyak.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode { LIGHT, DARK, AUTO }

// Письменности персидского слова и языки перевода: что показывать в списке и в карточке
enum class Script { LA, FA, TG }
enum class Translation { EN, RU, DE }

// Настройки внешнего вида. Состояние Compose: экраны перерисовываются сразу после изменения
object AppSettings {
    private lateinit var prefs: SharedPreferences

    var theme by mutableStateOf(ThemeMode.DARK)
        private set
    var scripts by mutableStateOf(setOf(Script.LA, Script.FA))
        private set
    var translations by mutableStateOf(setOf(Translation.EN, Translation.RU))
        private set
    var serifExamples by mutableStateOf(true)
        private set
    var blur by mutableStateOf(true)
        private set
    var textScale by mutableFloatStateOf(1f)
        private set

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        theme = runCatching { ThemeMode.valueOf(prefs.getString("theme", null) ?: "") }.getOrDefault(ThemeMode.DARK)
        scripts = readSet("scripts", scripts) { Script.valueOf(it) }
        translations = readSet("translations", translations) { Translation.valueOf(it) }
        serifExamples = prefs.getBoolean("serif_examples", true)
        blur = prefs.getBoolean("blur", true)
        textScale = prefs.getFloat("text_scale", 1f)
    }

    private fun <T> readSet(key: String, fallback: Set<T>, parse: (String) -> T): Set<T> =
        prefs.getStringSet(key, null)
            ?.mapNotNull { runCatching { parse(it) }.getOrNull() }
            ?.toSet()
            ?.takeIf { it.isNotEmpty() }
            ?: fallback

    fun updateTheme(value: ThemeMode) {
        theme = value
        prefs.edit().putString("theme", value.name).apply()
    }

    // Последнюю включённую письменность выключить нельзя: иначе в строке не останется слова
    fun toggle(script: Script) {
        val next = if (script in scripts) scripts - script else scripts + script
        if (next.isEmpty()) return
        scripts = next
        prefs.edit().putStringSet("scripts", next.map { it.name }.toSet()).apply()
    }

    fun toggle(translation: Translation) {
        val next = if (translation in translations) translations - translation else translations + translation
        if (next.isEmpty()) return
        translations = next
        prefs.edit().putStringSet("translations", next.map { it.name }.toSet()).apply()
    }

    fun updateSerifExamples(value: Boolean) {
        serifExamples = value
        prefs.edit().putBoolean("serif_examples", value).apply()
    }

    fun updateBlur(value: Boolean) {
        blur = value
        prefs.edit().putBoolean("blur", value).apply()
    }

    fun updateTextScale(value: Float) {
        textScale = value
        prefs.edit().putFloat("text_scale", value).apply()
    }
}
