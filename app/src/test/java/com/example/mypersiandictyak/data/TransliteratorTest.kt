package com.example.mypersiandictyak.data

import org.junit.Assert.assertEquals
import org.junit.Test

// Те же примеры, что в tools/enrich/tajik.py и tools/transcription/validate.py: перенос правил не должен от них отличаться
class TransliteratorTest {

    @Test
    fun tajik() {
        val good = listOf(
            Triple("kétâb", "کتاب", "китоб"), Triple("dél", "دل", "дил"), Triple("péš", "پیش", "пеш"), Triple("zér", "زیر", "зер"),
            Triple("réxtan", "ریختن", "рехтан"), Triple("érân", "ایران", "эрон"), Triple("émrúz", "امروز", "имрӯз"),
            Triple("šé‘r", "شعر", "шеър"), Triple("méhmân", "مهمان", "меҳмон"), Triple("‘éšq", "عشق", "ишқ"), Triple("yák", "یک", "як"),
            Triple("čášm", "چشم", "чашм"), Triple("náv", "نو", "нав"), Triple("haftá", "هفته", "ҳафта"), Triple("kétâbí", "کتابی", "китобӣ"),
            Triple("dúst", "دوست", "дӯст"), Triple("âb-u havâ", "آب و هوا", "обу ҳаво"), Triple("tirá-vu târ", "تیره و تار", "тираву тор"),
            Triple("sahmé mumtâz", "سهم ممتاز", "саҳми мумтоз"), Triple("éjâzáé čâp", "اجازه چاپ", "иҷозаи чоп"), Triple("du‘â", "دعا", "дуо"),
            Triple("qat‘", "قطع", "қатъ"), Triple("ma‘ní", "معنی", "маънӣ"), Triple("médâram", "میدارم", "медорам"), Triple("bé", "بی", "бе"),
            Triple("ké", "که", "ки"), Triple("xayâl", "خیال", "хаёл"), Triple("seks", "سکس", "секс"), Triple("béhbud", "بهبود", "беҳбуд"),
            Triple("mé‘dá", "معده", "меъда"), Triple("pâyân", "پایان", "поён"), Triple("mutasaddíé bâr", "متصدی بار", "мутасаддии бор"),
            Triple("rávšan", "روشن", "равшан"), Triple("guzaštágân", "گذشتگان", "гузаштагон"), Triple("nék", "نیک", "нек"),
            Triple("namâyéš", "نمایش", "намоиш"), Triple("jâyé muqaddas", "جای مقدس", "ҷои муқаддас"), Triple("firéb", "فریب", "фиреб"),
            Triple("jâygâh", "جایگاه", "ҷойгоҳ"), Triple("éqtésâd", "اقتصاد", "иқтисод"), Triple("kardan", "کردن", "кардан"),
        )
        good.forEach { (la, fa, want) -> assertEquals("$la $fa", want, Transliterator.toTajik(la, fa)) }
    }

    @Test
    fun consonants() {
        val good = listOf("کتاب" to "kétâb", "هفته" to "haftá", "دوست" to "dúst", "نو" to "náv", "مقدس" to "muqaddas", "عشق" to "‘éšq",
            "نژاد" to "nážâd", "خواب" to "xâb", "اسموکینگ" to "smuking", "کردن" to "kardan", "آب و هوا" to "âb-u havâ", "نسبتاً" to "nésbatan")
        good.forEach { (fa, la) -> assertEquals("$fa $la", true, Transliterator.consonantsOk(fa, la)) }
        val bad = listOf("قطع" to "ghat‘", "کرن" to "kardan", "کردن" to "karan")
        bad.forEach { (fa, la) -> assertEquals("$fa $la", false, Transliterator.consonantsOk(fa, la)) }
        assertEquals(null, Transliterator.consonantsOk("", "kardan"))
    }

    @Test
    fun arabicLetters() {
        assertEquals("", Transliterator.arabicLetters("کردن"))
        assertEquals("ص ح", Transliterator.arabicLetters("صحیح"))
    }
}
