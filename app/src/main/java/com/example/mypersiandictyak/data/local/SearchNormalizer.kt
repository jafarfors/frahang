package com.example.mypersiandictyak.data.local

import java.text.Normalizer

// Приводит текст к виду для поиска: "Ketâb" → "ketab", "šumâr" → "shumar", "كتاب" → "کتاب".
// ДОЛЖНО совпадать с normalize() в tools/export_dictionary.py — иначе поиск не найдёт слова.
object SearchNormalizer {
    private val latin = mapOf("š" to "sh", "č" to "ch", "ž" to "zh", "ğ" to "gh", "'" to "", "’" to "", "ʼ" to "", "‘" to "", "-" to "")
    private val arabic = mapOf(
        "ي" to "ی", "ى" to "ی", "ك" to "ک", "ة" to "ه",
        "أ" to "ا", "إ" to "ا", "ٱ" to "ا", "‌" to " "
    )
    private val harakat = Regex("[ً-ٰٟ]")
    private val spaces = Regex("\\s+")

    fun normalize(text: String?): String {
        if (text.isNullOrEmpty()) return ""
        var t = text.lowercase()
        latin.forEach { (k, v) -> t = t.replace(k, v) }
        arabic.forEach { (k, v) -> t = t.replace(k, v) }
        t = harakat.replace(t, "")
        // Убираем диакритику латиницы и кириллицы (â, é, í, ё), арабские знаки не трогаем
        val decomposed = Normalizer.normalize(t, Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        for (c in decomposed) {
            if (Character.getType(c) != Character.NON_SPACING_MARK.toInt() || c in '؀'..'ۿ') sb.append(c)
        }
        t = Normalizer.normalize(sb, Normalizer.Form.NFC)
        return spaces.replace(t, " ").trim()
    }
}
