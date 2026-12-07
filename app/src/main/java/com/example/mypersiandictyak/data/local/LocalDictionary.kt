package com.example.mypersiandictyak.data.local

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.example.mypersiandictyak.data.DictionaryWord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

// Словарь внутри приложения (assets/dictionary.db, собирается tools/export_dictionary.py).
// Поиск идёт без интернета и не тратит трафик Supabase.
object LocalDictionary {

    private const val FILE = "dictionary.db"
    private const val PREFS = "local_dictionary"
    private const val KEY_INSTALLED_FOR = "installed_for_update"

    private val columns = listOf(
        "persian_fa", "persian_la",
        "synonyms_per_la", "synonyms_per_fa", "synonyms_non_persian_la", "synonyms_non_persian_fa",
        "english", "synonyms_en", "russian", "synonyms_ru",
        "examples_per_la", "examples_per_fa", "examples_en", "examples_ru",
        "persian_tg", "synonyms_per_tg", "synonyms_non_persian_tg", "examples_per_tg", "german", "synonyms_de",
    )
    private val selectColumns = (listOf("id") + columns).joinToString(", ")

    // Строки без арабицы и перевода (обрывки указателя другого словаря) в поиск не попадают
    private const val HAS_CONTENT =
        "(trim(coalesce(persian_fa, '')) <> '' OR trim(coalesce(english, '')) <> '' OR trim(coalesce(russian, '')) <> '')"

    private lateinit var appContext: Context
    private val mutex = Mutex()
    private var db: SQLiteDatabase? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private suspend fun database(): SQLiteDatabase = withContext(Dispatchers.IO) {
        mutex.withLock { db ?: open().also { db = it } }
    }

    // Копируем базу из assets при первом запуске и после каждого обновления приложения
    // (в новой версии может быть свежая выгрузка словаря)
    private fun open(): SQLiteDatabase {
        val file = appContext.getDatabasePath(FILE)
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val updateTime = appContext.packageManager.getPackageInfo(appContext.packageName, 0).lastUpdateTime
        if (!file.exists() || prefs.getLong(KEY_INSTALLED_FOR, -1) != updateTime) {
            copyFromAssets(file)
            // Копия из приложения могла быть старше уже докачанного: докачку запускаем сразу, не ждём суток.
            // "last_sync_attempt" — ключ из DictionarySync (те же настройки local_dictionary)
            prefs.edit().putLong(KEY_INSTALLED_FOR, updateTime).remove("last_sync_attempt").apply()
        }
        return SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE)
    }

    private fun copyFromAssets(target: File) {
        target.parentFile?.mkdirs()
        val tmp = File(target.path + ".tmp")
        appContext.assets.open(FILE).use { input -> tmp.outputStream().use { input.copyTo(it) } }
        File(target.path + "-journal").delete()
        tmp.renameTo(target)
    }

    // Копия словаря из приложения (при первом запуске) и открытие базы, до первого поиска
    suspend fun prepare() {
        database()
    }

    // Сначала точное совпадение, потом начало слова, потом вхождение, в конце — совпадения в синонимах
    suspend fun search(query: String, limit: Int, offset: Int): List<DictionaryWord> {
        val q = escapeLike(SearchNormalizer.normalize(query).replace("|", " "))
        if (q.isEmpty()) return emptyList()
        val db = database()
        return withContext(Dispatchers.IO) {
            db.rawQuery(
                """
                SELECT $selectColumns FROM words
                WHERE (search_main LIKE ?1 ESCAPE '\' OR search_syn LIKE ?1 ESCAPE '\')
                    AND $HAS_CONTENT
                ORDER BY CASE
                    WHEN search_main LIKE ?2 ESCAPE '\' THEN 0
                    WHEN search_main LIKE ?3 ESCAPE '\' THEN 1
                    WHEN search_main LIKE ?1 ESCAPE '\' THEN 2
                    WHEN search_syn LIKE ?2 ESCAPE '\' THEN 3
                    ELSE 4 END,
                    length(persian_la), id
                LIMIT $limit OFFSET $offset
                """.trimIndent(),
                arrayOf("%$q%", "%|$q|%", "%|$q%")
            ).use { it.readWords() }
        }
    }

    suspend fun getWord(id: Long): DictionaryWord? = getWords(listOf(id)).firstOrNull()

    suspend fun getWords(ids: List<Long>): List<DictionaryWord> {
        if (ids.isEmpty()) return emptyList()
        val db = database()
        return withContext(Dispatchers.IO) {
            ids.chunked(500).flatMap { chunk ->
                db.rawQuery(
                    "SELECT $selectColumns FROM words WHERE id IN (${chunk.joinToString(",") { "?" }})",
                    chunk.map { it.toString() }.toTypedArray()
                ).use { it.readWords() }
            }
        }
    }

    // Слово с тем же написанием (для предупреждения о дубликате). Сервер проверяет то же самое
    suspend fun findSame(la: String?, fa: String?, exceptId: Long?): DictionaryWord? {
        val l = la?.trim()?.lowercase().orEmpty()
        val f = fa?.trim().orEmpty()
        if (l.isEmpty() && f.isEmpty()) return null
        val db = database()
        return withContext(Dispatchers.IO) {
            db.rawQuery(
                "SELECT $selectColumns FROM words WHERE ((?1 <> '' AND persian_la = ?1) OR (?2 <> '' AND persian_fa = ?2)) AND id <> ?3 LIMIT 1",
                arrayOf(l, f, (exceptId ?: -1L).toString())
            ).use { it.readWords().firstOrNull() }
        }
    }

    // Случайные слова для заданий. needEnglish: строки с арабицей, но без английского перевода (их около 1 600)
    suspend fun randomWords(needEnglish: Boolean, limit: Int): List<DictionaryWord> {
        val db = database()
        val where = if (needEnglish) {
"trim(coalesce(english, '')) = '' AND trim(coalesce(persian_fa, '')) <> '' AND trim(coalesce(persian_la, '')) <> ''"
        } else {
            "trim(coalesce(persian_fa, '')) <> '' AND trim(coalesce(persian_la, '')) <> '' " +
                "AND (trim(coalesce(english, '')) <> '' OR trim(coalesce(russian, '')) <> '')"
        }
        return withContext(Dispatchers.IO) {
            db.rawQuery("SELECT $selectColumns FROM words WHERE $where ORDER BY random() LIMIT $limit", null).use { it.readWords() }
        }
    }

    suspend fun meta(key: String): String? {
        val db = database()
        return withContext(Dispatchers.IO) {
            db.rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf(key)).use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }
    }

    // Записывает изменённые на сервере слова и новую отметку синхронизации одной транзакцией
    suspend fun upsert(words: List<DictionaryWord>, syncedAt: String) {
        val db = database()
        withContext(Dispatchers.IO) {
            db.beginTransaction()
            try {
                words.forEach { db.insertWithOnConflict("words", null, it.toValues(), SQLiteDatabase.CONFLICT_REPLACE) }
                db.insertWithOnConflict(
                    "meta", null,
                    ContentValues().apply { put("key", "synced_at"); put("value", syncedAt) },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    private fun escapeLike(s: String) = s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    private fun Cursor.readWords(): List<DictionaryWord> {
        val out = ArrayList<DictionaryWord>(count)
        while (moveToNext()) {
            fun s(i: Int) = if (isNull(i)) null else getString(i)
            fun list(i: Int) = s(i)?.let { Json.decodeFromString<List<String>>(it) }
            out += DictionaryWord(
                id = getLong(0),
                persianFa = s(1), persianLa = s(2),
                synonymsPerLa = list(3), synonymsPerFa = list(4),
                synonymsNonPersianLa = list(5), synonymsNonPersianFa = list(6),
                english = s(7), synonymsEn = list(8),
                russian = s(9), synonymsRu = list(10),
                examplesPerLa = list(11), examplesPerFa = list(12),
                examplesEn = list(13), examplesRu = list(14),
                persianTg = s(15), synonymsPerTg = list(16), synonymsNonPersianTg = list(17),
                examplesPerTg = list(18), german = s(19), synonymsDe = list(20),
            )
        }
        return out
    }

    private fun DictionaryWord.toValues() = ContentValues().apply {
        fun json(v: List<String>?) = v?.takeIf { it.isNotEmpty() }?.let { Json.encodeToString(it) }
        put("id", id)
        put("persian_fa", persianFa); put("persian_la", persianLa)
        put("synonyms_per_la", json(synonymsPerLa)); put("synonyms_per_fa", json(synonymsPerFa))
        put("synonyms_non_persian_la", json(synonymsNonPersianLa)); put("synonyms_non_persian_fa", json(synonymsNonPersianFa))
        put("english", english); put("synonyms_en", json(synonymsEn))
        put("russian", russian); put("synonyms_ru", json(synonymsRu))
        put("examples_per_la", json(examplesPerLa)); put("examples_per_fa", json(examplesPerFa))
        put("examples_en", json(examplesEn)); put("examples_ru", json(examplesRu))
        put("persian_tg", persianTg); put("synonyms_per_tg", json(synonymsPerTg))
        put("synonyms_non_persian_tg", json(synonymsNonPersianTg)); put("examples_per_tg", json(examplesPerTg))
        put("german", german); put("synonyms_de", json(synonymsDe))
        put("search_main", pack(persianLa, persianFa, english, russian, persianTg, german))
        put("search_syn", pack(synonymsPerLa, synonymsPerFa, synonymsNonPersianLa, synonymsNonPersianFa, synonymsEn, synonymsRu, synonymsPerTg, synonymsNonPersianTg, synonymsDe))
    }

    // Тот же формат, что в export_dictionary.py: |слово|слово|
    private fun pack(vararg values: Any?): String {
        val parts = values.flatMap { v ->
            when (v) {
                is List<*> -> v.map { SearchNormalizer.normalize(it as String?) }
                else -> listOf(SearchNormalizer.normalize(v as String?))
            }
        }.filter { it.isNotEmpty() }
        return "|" + parts.joinToString("|") + "|"
    }
}
