package com.example.mypersiandictyak.data

// Готовит поля слова для экранов с учётом выбранных письменностей и языков перевода
object DictionaryFormatter {

    private fun clean(items: List<String>?): List<String> =
        items.orEmpty().map { it.trim() }.filter { it.isNotBlank() }.distinct()

    fun word(word: DictionaryWord, script: Script): String = when (script) {
        Script.LA -> word.persianLa
        Script.FA -> word.persianFa
        Script.TG -> word.persianTg
    }?.trim().orEmpty()

    // Переводы в порядке EN, RU, DE. Если на выбранных языках пусто, показываем любой имеющийся
    fun translations(word: DictionaryWord, selected: Set<Translation>): List<String> {
        val all = listOf(Translation.EN to word.english, Translation.RU to word.russian, Translation.DE to word.german)
            .mapNotNull { (lang, text) -> text?.trim()?.takeIf { it.isNotEmpty() }?.let { lang to it } }
        return all.filter { it.first in selected }.ifEmpty { all.take(1) }.map { it.second }
    }

    fun translationSynonyms(word: DictionaryWord, language: Translation): List<String> = clean(
        when (language) {
            Translation.EN -> word.synonymsEn
            Translation.RU -> word.synonymsRu
            Translation.DE -> word.synonymsDe
        }
    )

    // Значение в выбранных письменностях: "yâr · یار". Сёстры идут по одному номеру
    private fun lines(scripts: Set<Script>, la: List<String>?, fa: List<String>?, tg: List<String>?): List<String> {
        val size = maxOf(la?.size ?: 0, fa?.size ?: 0, tg?.size ?: 0)
        return (0 until size).mapNotNull { i ->
            val selected = listOfNotNull(
                la?.getOrNull(i)?.takeIf { Script.LA in scripts },
                fa?.getOrNull(i)?.takeIf { Script.FA in scripts },
                tg?.getOrNull(i)?.takeIf { Script.TG in scripts },
            ).map { it.trim() }.filter { it.isNotEmpty() }
            val any = la?.getOrNull(i) ?: fa?.getOrNull(i) ?: tg?.getOrNull(i)
            selected.joinToString(" · ").ifEmpty { any?.trim() }?.takeIf { it.isNotEmpty() }
        }.distinct()
    }

    fun persianSynonyms(word: DictionaryWord, scripts: Set<Script>): List<String> =
        lines(scripts, word.synonymsPerLa, word.synonymsPerFa, word.synonymsPerTg)

    fun foreignSynonyms(word: DictionaryWord, scripts: Set<Script>): List<String> =
        lines(scripts, word.synonymsNonPersianLa, word.synonymsNonPersianFa, word.synonymsNonPersianTg)

    data class Example(val la: String?, val fa: String?, val tg: String?, val translation: String?)

    fun examples(word: DictionaryWord, scripts: Set<Script>, selected: Set<Translation>): List<Example> {
        val size = maxOf(word.examplesPerFa?.size ?: 0, word.examplesPerLa?.size ?: 0)
        return (0 until size).map { i ->
            val translation = buildList {
                if (Translation.EN in selected) word.examplesEn?.getOrNull(i)?.let { add(it) }
                if (Translation.RU in selected) word.examplesRu?.getOrNull(i)?.let { add(it) }
            }.map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { null }
            Example(
                la = word.examplesPerLa?.getOrNull(i)?.takeIf { Script.LA in scripts },
                fa = word.examplesPerFa?.getOrNull(i)?.takeIf { Script.FA in scripts },
                tg = word.examplesPerTg?.getOrNull(i)?.takeIf { Script.TG in scripts },
                translation = translation,
            )
        }
    }

    // Ключ для скрытия дублей: в базе одно и то же слово встречается несколько раз
    fun dedupKey(word: DictionaryWord): String =
        listOf(word.persianFa, word.persianLa, word.english, word.russian)
            .joinToString("|") { it?.trim()?.lowercase().orEmpty() }
}
