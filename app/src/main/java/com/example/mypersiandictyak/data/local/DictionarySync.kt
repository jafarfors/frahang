package com.example.mypersiandictyak.data.local

import android.content.Context
import android.util.Log
import com.example.mypersiandictyak.data.DictionaryWord
import com.example.mypersiandictyak.data.SupabaseProvider
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class ChangedWord(
    val id: Long,
    @SerialName("persian_fa") val persianFa: String? = null,
    @SerialName("persian_la") val persianLa: String? = null,
    @SerialName("synonyms_per_la") val synonymsPerLa: List<String>? = null,
    @SerialName("synonyms_per_fa") val synonymsPerFa: List<String>? = null,
    @SerialName("synonyms_non_persian_la") val synonymsNonPersianLa: List<String>? = null,
    @SerialName("synonyms_non_persian_fa") val synonymsNonPersianFa: List<String>? = null,
    val english: String? = null,
    @SerialName("synonyms_en") val synonymsEn: List<String>? = null,
    val russian: String? = null,
    @SerialName("synonyms_ru") val synonymsRu: List<String>? = null,
    @SerialName("examples_per_la") val examplesPerLa: List<String>? = null,
    @SerialName("examples_per_fa") val examplesPerFa: List<String>? = null,
    @SerialName("examples_en") val examplesEn: List<String>? = null,
    @SerialName("examples_ru") val examplesRu: List<String>? = null,
    @SerialName("persian_tg") val persianTg: String? = null,
    @SerialName("synonyms_per_tg") val synonymsPerTg: List<String>? = null,
    @SerialName("synonyms_non_persian_tg") val synonymsNonPersianTg: List<String>? = null,
    @SerialName("examples_per_tg") val examplesPerTg: List<String>? = null,
    val german: String? = null,
    @SerialName("synonyms_de") val synonymsDe: List<String>? = null,
    @SerialName("updated_at") val updatedAt: String,
) {
    fun toWord() = DictionaryWord(
        id, persianFa, persianLa, synonymsPerLa, synonymsPerFa, synonymsNonPersianLa, synonymsNonPersianFa,
        english, synonymsEn, russian, synonymsRu, examplesPerLa, examplesPerFa, examplesEn, examplesRu,
        persianTg, synonymsPerTg, synonymsNonPersianTg, examplesPerTg, german, synonymsDe
    )
}

// Раз в 3 часа (при запуске приложения) докачивает слова, изменённые или добавленные на сервере после выгрузки
// (колонка dictionary.updated_at, миграция 000005). Трафик — только изменения.
object DictionarySync {

    private const val TAG = "Frahang"
    private const val PREFS = "local_dictionary"
    private const val KEY_LAST_ATTEMPT = "last_sync_attempt"
    private const val INTERVAL_MS = 3 * 60 * 60 * 1000L
    private const val PAGE = 500

    suspend fun syncIfDue(context: Context) {
        if (!com.example.mypersiandictyak.data.Features.server) return
        // Сначала открываем базу: после обновления приложения она кладётся заново и сбрасывает отметку ниже
        runCatching { LocalDictionary.meta("synced_at") }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(KEY_LAST_ATTEMPT, 0) < INTERVAL_MS) return

        runCatching {
            var since = LocalDictionary.meta("synced_at") ?: return
            var total = 0
            while (true) {
                val page = SupabaseProvider.client.postgrest.from("dictionary").select(Columns.ALL) {
                    filter { gt("updated_at", since) }
                    order("updated_at", Order.ASCENDING)
                    limit(PAGE.toLong())
                }.decodeList<ChangedWord>()
                if (page.isEmpty()) break
                since = page.last().updatedAt
                LocalDictionary.upsert(page.map { it.toWord() }, syncedAt = since)
                total += page.size
                if (page.size < PAGE) break
            }
            // Отметку ставим только после удачи: без интернета попробуем снова при следующем запуске
            prefs.edit().putLong(KEY_LAST_ATTEMPT, now).apply()
            if (total > 0) Log.i(TAG, "dictionary sync: $total words updated")
        }.onFailure { Log.w(TAG, "dictionary sync failed", it) }
    }
}
