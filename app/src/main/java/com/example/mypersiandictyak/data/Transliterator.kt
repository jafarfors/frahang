package com.example.mypersiandictyak.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Конвертация арабица ↔ латиница ↔ кириллица для формы «Добавить слово».
// Те же правила, что в dict_manager: tools/dict_manager/convert.py, tools/transcription/validate.py, tools/enrich/tajik.py.
// Данные: assets/translit/ (собирает tools/export_translit.py).
object Transliterator {

    // EXACT: слово есть в словаре слов. COMPOSED: собрано из известных слов. GUESS: по правилам, гласные могут быть неверны
    enum class Kind { EXACT, COMPOSED, GUESS }

    data class Answer(val text: String, val kind: Kind)

    private class Data(val lex: Map<String, String>, val rev: Map<String, String>, val loans: Map<String, List<String>>)

    private lateinit var appContext: Context
    @Volatile private var data: Data? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private suspend fun data(): Data = data ?: withContext(Dispatchers.IO) {
        synchronized(this@Transliterator) { data ?: load().also { data = it } }
    }

    private fun load(): Data {
        val lex = HashMap<String, String>(20000)
        val rev = HashMap<String, String>(20000)
        val loans = HashMap<String, List<String>>(6000)
        runCatching {
            appContext.assets.open("translit/lexicon.tsv").bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val t = line.indexOf('\t')
                    if (t > 0) {
                        val fa = line.substring(0, t)
                        val la = line.substring(t + 1)
                        lex.putIfAbsent(fa, la)
                        rev.putIfAbsent(la, fa)
                    }
                }
            }
            appContext.assets.open("translit/loans.tsv").bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val t = line.indexOf('\t')
                    if (t > 0) loans[line.substring(0, t)] = line.substring(t + 1).split('|').filter { it.isNotEmpty() }
                }
            }
        }
        return Data(lex, rev, loans)
    }

    private const val VOWELS = "aâáeéiíuú"
    private val HARAKAT = Regex("[ً-ْٰ]")
    private val ZW = Regex("[‌‍]")
    private val SPACES = Regex("\\s+")
    private const val TANVIN = 'ً'

    private val LA2FA = mapOf(
        'b' to "ب", 'p' to "پ", 't' to "ت", 'j' to "ج", 'č' to "چ", 'x' to "خ", 'd' to "د", 'r' to "ر", 'z' to "ز", 'ž' to "ژ",
        's' to "س", 'š' to "ش", '‘' to "ع", 'ğ' to "غ", 'f' to "ف", 'q' to "ق", 'k' to "ک", 'g' to "گ", 'l' to "ل", 'm' to "م",
        'n' to "ن", 'v' to "و", 'h' to "ه", 'y' to "ی",
    )
    private val FA2LA = mapOf(
        'ب' to "b", 'پ' to "p", 'ت' to "t", 'ث' to "s", 'ج' to "j", 'چ' to "č", 'ح' to "h", 'خ' to "x", 'د' to "d", 'ذ' to "z",
        'ر' to "r", 'ز' to "z", 'ژ' to "ž", 'س' to "s", 'ش' to "š", 'ص' to "s", 'ض' to "z", 'ط' to "t", 'ظ' to "z", 'ع' to "‘",
        'غ' to "ğ", 'ف' to "f", 'ق' to "q", 'ک' to "k", 'گ' to "g", 'ل' to "l", 'م' to "m", 'ن' to "n", 'آ' to "â", 'ء' to "‘",
        'ئ' to "‘", 'ؤ' to "‘", 'أ' to "a", 'إ' to "é",
    )

    // Окончания и приставки: латиница, арабица
    private val SUFFIXES = listOf(
        "hâ" to "ها", "ân" to "ان", "âná" to "انه", "ágí" to "گی", "ágân" to "گان", "í" to "ی", "âní" to "انی",
        "âí" to "ایی", "am" to "م", "at" to "ت", "aš" to "ش", "ad" to "د", "and" to "ند", "ím" to "یم",
        "ánd" to "اند", "dan" to "دن", "tan" to "تن", "tar" to "تر", "tarin" to "ترین", "âk" to "اک", "gar" to "گر", "á" to "ه",
    )
    private val PREFIXES = listOf(
        "namé" to "نمی", "mé" to "می", "bé" to "بی", "nâ" to "نا", "na" to "ن", "ba" to "ب", "bar" to "بر",
        "dar" to "در", "ham" to "هم", "pur" to "پر", "xuš" to "خوش", "kam" to "کم", "bâz" to "باز",
    )
    private val SUFFIXES_BY_FA = SUFFIXES.sortedByDescending { it.second.length }
    private val PREFIXES_BY_FA = PREFIXES.sortedByDescending { it.second.length }

    fun cleanFa(fa: String): String =
        SPACES.replace(ZW.replace(HARAKAT.replace(fa, "").replace('ي', 'ی').replace('ى', 'ی').replace('ك', 'ک'), " "), " ").trim()

    private fun key(fa: String) = cleanFa(fa.replace("ٔ", "")).replace(" ", "")

    // ── Арабица → латиница ───────────────────────────────────────────────────
    suspend fun toLa(fa: String): Answer {
        val d = data()
        val clean = cleanFa(fa)
        if (clean.isEmpty()) return Answer("", Kind.EXACT)
        d.lex[clean]?.let { return Answer(tanvin(fa, it), Kind.EXACT) }
        // می روم → میروم: приставка пишется слитно
        val words = Regex("(^| )(ن?می) ").replace(clean, "$1$2").split(' ').filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        var worst = Kind.EXACT
        for (w in words) {
            if (w == "و" && out.isNotEmpty()) {
                // Пара с و: после гласной -vu, после согласной -u
                val prev = out.removeAt(out.size - 1)
                out += prev + if (prev.last() in VOWELS) "-vu" else "-u"
                continue
            }
            val (la, kind) = faWord(d, w)
            out += la
            if (kind.ordinal > worst.ordinal) worst = kind
        }
        if (out.size > 1 && worst == Kind.EXACT) worst = Kind.COMPOSED
        return Answer(tanvin(fa, out.joinToString(" ")), worst)
    }

    private fun faWord(d: Data, w: String): Pair<String, Kind> {
        d.lex[w]?.let { return it to Kind.EXACT }
        for ((head, faHead) in PREFIXES_BY_FA) {
            if (w.startsWith(faHead) && w.length - faHead.length > 1) {
                d.lex[w.substring(faHead.length)]?.let { return (head + it) to Kind.COMPOSED }
            }
        }
        for ((tail, faTail) in SUFFIXES_BY_FA) {
            if (w.endsWith(faTail) && w.length - faTail.length > 1) {
                val stem = w.substring(0, w.length - faTail.length)
                d.lex[stem]?.let { return (it + tail) to Kind.COMPOSED }
                // خانگی → xânágí
                if (faTail == "گی" || faTail == "گان") d.lex[stem + "ه"]?.let { return (it.dropLast(1) + tail) to Kind.COMPOSED }
            }
        }
        // Слитное написание двух известных слов
        var best: Pair<Int, String>? = null
        for (cut in 2 until w.length - 1) {
            val a = d.lex[w.substring(0, cut)]
            val b = d.lex[w.substring(cut)]
            if (a != null && b != null) {
                val score = minOf(cut, w.length - cut)
                if (best == null || score > best.first) best = score to (a + b)
            }
        }
        best?.let { return it.second to Kind.COMPOSED }
        return faWordByRules(w) to Kind.GUESS
    }

    private fun faWordByRules(w: String): String {
        val sb = StringBuilder()
        val n = w.length
        w.forEachIndexed { i, c ->
            val first = i == 0
            val last = i == n - 1
            sb.append(
                when {
                    c in FA2LA -> FA2LA.getValue(c)
                    c == 'ا' -> if (first) "a" else "â"
                    c == 'و' -> if (first) "v" else if (!last) "ú" else "u"
                    c == 'ی' -> if (first) "y" else if (last) "í" else "i"
                    c == 'ه' -> if (last && n > 2) "á" else "h"
                    else -> c.toString()
                }
            )
        }
        return sb.toString()
    }

    // Слова на اً всегда читаются на -an: قبلاً → qablan
    private fun tanvin(fa: String, la: String): String {
        val fw = fa.trim().split(SPACES)
        val lw = la.split(' ')
        if (fw.size != lw.size) return la
        return lw.mapIndexed { i, l ->
            val f = fw[i]
            if (f.endsWith("ا$TANVIN") || f.endsWith("${TANVIN}ا")) {
                if (l.endsWith("an")) l else l.replace(Regex("[$VOWELS]$"), "") + "an"
            } else l
        }.joinToString(" ")
    }

    // ── Латиница → арабица ───────────────────────────────────────────────────
    suspend fun toFa(la: String): Answer {
        val d = data()
        val text = SPACES.replace(la.trim().lowercase(), " ")
        if (text.isEmpty()) return Answer("", Kind.EXACT)
        d.rev[text]?.let { return Answer(it, Kind.EXACT) }
        val parts = ArrayList<String>()
        var worst = Kind.EXACT
        for (t in text.split(' ')) {
            val (fa, kind) = tokenFa(d, t)
            parts += fa
            if (kind.ordinal > worst.ordinal) worst = kind
        }
        if (parts.size > 1 && worst == Kind.EXACT) worst = Kind.COMPOSED
        return Answer(parts.joinToString(" "), worst)
    }

    private fun tokenFa(d: Data, token: String): Pair<String, Kind> {
        Regex("(.+)-v?u").matchEntire(token)?.let { m ->           // âb-u → آب و
            val (fa, kind) = tokenFa(d, m.groupValues[1])
            return "$fa و" to kind
        }
        val w = token.replace("-", "")
        d.rev[w]?.let { return it to Kind.EXACT }
        if (w.length > 2) {
            if (w.endsWith("é")) d.rev[w.dropLast(1)]?.let { return it to Kind.COMPOSED }     // изафет: kétâbé
            for ((tail, faTail) in SUFFIXES) {
                if (!w.endsWith(tail)) continue
                val stem = w.dropLast(tail.length)
                if (stem.length > 1) d.rev[stem]?.let { return (it + faTail) to Kind.COMPOSED }
                if (tail.startsWith("á") && tail != "á") d.rev[stem + "á"]?.let { return (it.dropLast(1) + faTail) to Kind.COMPOSED }
            }
            for ((head, faHead) in PREFIXES) {
                if (w.startsWith(head) && w.length - head.length > 1) {
                    d.rev[w.substring(head.length)]?.let { return (faHead + it) to Kind.COMPOSED }
                }
            }
            // Слитное слово из двух известных: xušmanzar
            var best: Pair<Int, String>? = null
            for (cut in 3..w.length - 3) {
                val a = d.rev[w.substring(0, cut)]
                val b = d.rev[w.substring(cut)]
                if (a != null && b != null) {
                    val score = minOf(cut, w.length - cut)
                    if (best == null || score > best.first) best = score to "$a $b"
                }
            }
            best?.let { return it.second to Kind.COMPOSED }
        }
        return laWordByRules(w) to Kind.GUESS
    }

    private fun laWordByRules(word: String): String {
        val w = word.replace(Regex("[’'ʼ`´]"), "‘").replace('o', 'u').replace('w', 'v').replace('c', 'k')
        val sb = StringBuilder()
        val n = w.length
        w.forEachIndexed { i, c ->
            val first = i == 0
            val last = i == n - 1
            when {
                c in LA2FA -> if (!(i > 0 && w[i - 1] == c)) sb.append(LA2FA.getValue(c))   // удвоение пишется одной буквой
                c == 'â' -> sb.append(if (first) "آ" else "ا")
                c == 'á' -> sb.append(if (last) "ه" else if (first) "ا" else "")
                c == 'a' || c == 'e' -> sb.append(if (first || last) "ا" else "")
                c == 'é' -> sb.append(if (first) "ا" else if (last) "ه" else "")
                c == 'i' || c == 'í' -> sb.append(if (first) "ای" else "ی")
                c == 'u' -> sb.append(if (first) "ا" else if (last) "و" else "")
                c == 'ú' -> sb.append(if (first) "او" else "و")
            }
        }
        return sb.toString()
    }

    // ── Согласные латиницы против арабицы ────────────────────────────────────
    private val CONS = mapOf(
        'ب' to "b", 'پ' to "p", 'ت' to "t", 'ث' to "s", 'ج' to "j", 'چ' to "č", 'ح' to "h", 'خ' to "x", 'د' to "d",
        'ذ' to "z", 'ر' to "r", 'ز' to "z", 'ژ' to "ž", 'س' to "s", 'ش' to "š", 'ص' to "s", 'ض' to "z", 'ط' to "t",
        'ظ' to "z", 'ع' to "‘", 'غ' to "ğ", 'ف' to "f", 'ق' to "q", 'ک' to "k", 'ك' to "k", 'گ' to "g", 'ل' to "l",
        'م' to "m", 'ن' to "n",
    )
    // Слабые буквы могут быть гласной, согласной или молчать
    private val WEAK = mapOf(
        'ا' to "[$VOWELS]?", 'آ' to "â", 'أ' to "[aâu‘]?", 'إ' to "[éi]?", 'ٱ' to "[aâ]?",
        'و' to "(?:v{1,2}|[uúá]|áv)?", 'ی' to "(?:y{1,2}|[iíéâa]|áy|éy)?", 'ي' to "(?:y{1,2}|[iíéâa]|áy)?",
        'ى' to "[âa]?", 'ه' to "(?:h{1,2}|á|é)?", 'ہ' to "(?:h{1,2}|á|é)?", 'ة' to "[át]?",
        'ء' to "(?:‘|y)?", 'ئ' to "(?:‘|y|[iíé])?", 'ؤ' to "(?:‘|[uú])?",
    )

    // true: согласные сходятся, false: нет, null: проверять нечего (поле пусто или в арабице чужие знаки)
    fun consonantsOk(fa: String, la: String): Boolean? {
        val f = SPACES.replace(ZW.replace(HARAKAT.replace(fa, ""), ""), "")
        val l = SPACES.replace(la.trim().lowercase(), "").replace("-", "")
        if (f.isEmpty() || l.isEmpty()) return null
        val gap = "[$VOWELS]*"
        val parts = ArrayList<String>()
        f.forEachIndexed { i, ch ->
            parts += when {
                ch == 'ا' && i == f.length - 1 -> "(?:an|[$VOWELS])?"     // конечный танвин: نسبتا → nésbatan
                ch == 'ع' -> "‘"
                ch in CONS -> CONS.getValue(ch) + "{1,2}"
                ch in WEAK -> WEAK.getValue(ch)
                else -> return null
            }
        }
        return Regex(gap + parts.joinToString(gap) + gap).matches(l)
    }

    // ── Арабизмы ─────────────────────────────────────────────────────────────
    // Слово из списка арабизмов автора: иранские замены (могут быть пустыми). null: в списке нет
    suspend fun loan(fa: String): List<String>? = data().loans[key(fa)]

    // Буквы, редкие в иранских словах. Подозрение, не ошибка: ошибается на تهران, صد
    fun arabicLetters(fa: String): String = fa.filter { it in "ثحذصضطظع" }.toSet().joinToString(" ")

    // ── Латиница → таджикская кириллица ──────────────────────────────────────
    private val SIMPLE = mapOf(
        'a' to "а", 'â' to "о", 'á' to "а", 'b' to "б", 'd' to "д", 'f' to "ф", 'g' to "г", 'ğ' to "ғ", 'h' to "ҳ", 'i' to "и",
        'í' to "ӣ", 'j' to "ҷ", 'k' to "к", 'l' to "л", 'm' to "м", 'n' to "н", 'p' to "п", 'q' to "қ", 'r' to "р", 's' to "с",
        'š' to "ш", 't' to "т", 'u' to "у", 'ú' to "ӯ", 'v' to "в", 'x' to "х", 'z' to "з", 'ž' to "ж", 'č' to "ч",
    )
    private val YOT = mapOf('a' to "я", 'á' to "я", 'â' to "ё", 'u' to "ю", 'e' to "е", 'é' to "е")

    // é даёт «и» (kétâb → китоб) или «е» (péš → пеш): решает арабица, если она есть
    fun toTajik(la: String, fa: String?): String {
        val text = la.trim().lowercase()
        if (text.isEmpty()) return ""
        var hits: Set<Int>? = if (fa.isNullOrBlank()) null else eOnYeh(text.replace(Regex("[\\s-]+"), ""), fa)
        if (!fa.isNullOrBlank() && HARAKAT.replace(fa.trim(), "").startsWith("ای") && text.startsWith("é")) {
            hits = (hits ?: emptySet()) + 0      // ایران → эрон
        }
        val sb = StringBuilder()
        var pos = 0
        for (tok in text.split(Regex("(?<=\\s)|(?=\\s)"))) {
            if (tok.isBlank()) { sb.append(tok); continue }
            val clean = tok.replace("-", "")
            val local = hits?.filter { it >= pos && it < pos + clean.length }?.map { it - pos }?.toSet()
            sb.append(tajikWord(clean, local))
            pos += clean.length
        }
        return sb.toString()
    }

    // Позиции é, которые стоят на месте ی. null, если латиницу с арабицей выровнять не удалось
    private fun eOnYeh(la: String, fa: String): Set<Int>? {
        val gap = "[$VOWELS]*?"
        val parts = ArrayList<String>()
        var groups = 0
        for (ch in ZW.replace(HARAKAT.replace(fa, ""), "")) {
            when {
                ch in CONS -> parts += CONS.getValue(ch) + "{1,2}"
                ch in "یيى" -> { parts += "(?<y$groups>y{1,2}|[iíéâa]|áy|éy)?"; groups++ }
                ch in "اآأإٱ" -> parts += "[$VOWELS]?"
                ch == 'و' -> parts += "(?:v{1,2}|[uúá]|áv)?"
                ch in "هہة" -> parts += "(?:h{1,2}|á|é|t)?"
                ch in "ءئؤ" -> parts += "(?:‘|y|[$VOWELS])?"
                ch.isWhitespace() -> {}
                else -> return null
            }
        }
        val m = Regex(gap + parts.joinToString(gap) + gap).matchEntire(la) ?: return null
        val hits = HashSet<Int>()
        for (n in 0 until groups) {
            val range = m.groups["y$n"]?.range ?: continue
            for (i in range) if (la[i] == 'é') hits += i
        }
        return hits
    }

    private fun tajikWord(w: String, yeh: Set<Int>?): String {
        val out = ArrayList<String>()
        val n = w.length
        for (i in 0 until n) {
            val c = w[i]
            val prev = if (i > 0) w[i - 1] else ' '
            val next = if (i + 1 < n) w[i + 1] else ' '
            when {
                c == 'y' -> {
                    if (prev == 'â' && next == 'é') continue                       // namâyéš → намоиш
                    if (next in YOT && next != 'é' && next != 'e') continue        // ya, yâ, yu пишет следующая буква
                    out += "й"
                }
                prev == 'y' && c in YOT && c != 'é' && c != 'e' -> out += YOT.getValue(c)
                c == '‘' -> {
                    // Начальная ع не пишется, между гласными тоже: ‘éšq → ишқ, du‘â → дуо; иначе ъ
                    if (i == 0 || (prev in VOWELS && next in VOWELS)) continue
                    out += "ъ"
                }
                c == 'é' && prev == 'í' -> { out[out.size - 1] = "и"; out += "и" }  // изафет после -í
                c == 'é' -> {
                    val beforeSoft = next == 'h' || (next == '‘' && (i + 2 >= n || w[i + 2] !in VOWELS))
                    val isE = beforeSoft || (yeh != null && i in yeh)
                    out += when {
                        prev == 'y' && i >= 2 && w[i - 2] == 'â' -> "и"
                        i == 0 -> if (isE) "э" else "и"
                        else -> if (isE) "е" else "и"
                    }
                }
                c == 'e' -> out += if (i == 0) "э" else "е"
                c == '-' -> {}
                else -> out += SIMPLE[c] ?: c.toString()
            }
        }
        return out.joinToString("")
    }
}
