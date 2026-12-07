package com.example.mypersiandictyak.data

import java.text.Normalizer

// Проверка правописания по стандарту словаря (tools/transcription/RULES.md, tools/dict_manager/spell.py).
// Ошибки (error) сервер тоже не примет: это те же правила, что в private.value_ok. Подсказки (hint) не мешают отправке.
object  SpellCheck {

    enum class Kind { UPPERCASE, LOOKALIKE, QUOTE, DIGRAPH, NOT_ALPHABET, LATIN_IN_FA, NOT_ARABIC, NOT_CYRILLIC, ARABIC_IN_TRANSLATION, SEVERAL }

    data class Issue(val kind: Kind, val error: Boolean, val detail: String = "", val fix: String? = null)

    // Буквы алфавита автора, кнопками под полем латиницы
    val ALPHABET_KEYS = listOf("â", "á", "é", "í", "ú", "š", "č", "ž", "ğ", "‘")

    // Таджикские буквы, которых нет на русской клавиатуре
    val TAJIK_KEYS = listOf("ӣ", "ӯ", "қ", "ғ", "ҳ", "ҷ")

    private const val ALPHABET = "abdefghjklmnpqrstuvxyzâáéiíuúğšžč‘ -"
    private const val PUNCT = ".,!?:;«»()\"…–—/"   // «/» разделяет полустишия
    private const val QUOTES = "’'ʼ`´′‛ʻʹ"
    private val LOOKALIKE = mapOf(
        'ā' to 'â', 'ä' to 'â', 'à' to 'â', 'ī' to 'i', 'ì' to 'í', 'ū' to 'u', 'ù' to 'ú', 'ü' to 'u', 'ē' to 'é', 'è' to 'é',
        'ê' to 'é', 'ë' to 'é', 'ă' to 'a', 'î' to 'i', 'û' to 'u', 'ı' to 'i', 'ş' to 'š', 'ç' to 'č', 'ǧ' to 'ğ', 'ġ' to 'ğ',
    )
    private val DIGRAPHS = mapOf("sh" to "š", "ch" to "č", "zh" to "ž", "gh" to "ğ", "kh" to "x")
    private val FA_ALLOWED = Regex("^[\u0621-\u063A\u0640-\u0670\u0679-\u06D3\u06F0-\u06F9 \u200C\u200D\u060C\u061F\u061B-]+$")
    private val FA_EXAMPLE = Regex("^[\u0621-\u063A\u0640-\u0670\u0679-\u06D3\u06F0-\u06F9 \u200C\u200D\u060C\u061F\u061B\\-.,!?:;«»()\"…–—/]+$")
    private val ARABIC = Regex("[\u0600-\u06FF]")
    private val LATIN = Regex("[A-Za-z]")

    fun nfc(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFC)

    fun isLatinColumn(col: String) = col.endsWith("_la")
    fun isArabicColumn(col: String) = col.endsWith("_fa")
    fun isTajikColumn(col: String) = col.endsWith("_tg")

    fun check(col: String, raw: String): List<Issue> {
        val value = nfc(raw.trim().replace(Regex("\\s+"), " "))
        if (value.isEmpty()) return emptyList()
        val out = mutableListOf<Issue>()
        val example = col.startsWith("examples")
        when {
            isLatinColumn(col) -> {
                var t = value
                if (t.any { it in QUOTES }) {
                    t = t.map { if (it in QUOTES) '‘' else it }.joinToString("")
                    out += Issue(Kind.QUOTE, true, fix = t)
                }
                if (t != t.lowercase()) {
                    t = t.lowercase()
                    out += Issue(Kind.UPPERCASE, true, fix = t)
                }
                if (t.any { it in LOOKALIKE }) {
                    val letters = t.filter { it in LOOKALIKE }.toSet().joinToString(" ")
                    t = t.map { LOOKALIKE[it] ?: it }.joinToString("")
                    out += Issue(Kind.LOOKALIKE, true, letters, fix = t)
                }
                if (!example && t.any { it in ",/;" }) out += Issue(Kind.SEVERAL, true)
                val allowed = ALPHABET + if (example) PUNCT else ""
                val bad = t.filter { it !in allowed && it !in ",/;" }.toSet()
                if (bad.isNotEmpty()) out += Issue(Kind.NOT_ALPHABET, true, bad.joinToString(" "))
                DIGRAPHS.forEach { (dg, ok) ->
                    if (dg in t) out += Issue(Kind.DIGRAPH, false, "$dg → $ok", fix = t.replace(dg, ok))
                }
            }
            isArabicColumn(col) -> {
                val fixed = value.replace('ي', 'ی').replace('ى', 'ی').replace('ك', 'ک')
                if (LATIN.containsMatchIn(value)) out += Issue(Kind.LATIN_IN_FA, true)
                else if (!(if (example) FA_EXAMPLE else FA_ALLOWED).matches(fixed)) out += Issue(Kind.NOT_ARABIC, true)
                if (fixed != value) out += Issue(Kind.LOOKALIKE, true, "ي ك", fix = fixed)
            }
            isTajikColumn(col) -> if (LATIN.containsMatchIn(value) || ARABIC.containsMatchIn(value)) out += Issue(Kind.NOT_CYRILLIC, true)
            else -> if (ARABIC.containsMatchIn(value)) out += Issue(Kind.ARABIC_IN_TRANSLATION, true)
        }
        return out
    }

    // Список через запятую (примеры: по строкам) → значения
    fun split(col: String, text: String): List<String> =
        (if (col.startsWith("examples")) text.split("\n") else text.split(',', '،', '\n'))
            .map { nfc(it.trim().replace(Regex("\\s+"), " ")) }
            .filter { it.isNotEmpty() }

    fun join(col: String, items: List<String>?): String =
        items.orEmpty().joinToString(if (col.startsWith("examples")) "\n" else ", ")
}
