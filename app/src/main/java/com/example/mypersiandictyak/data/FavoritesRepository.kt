package com.example.mypersiandictyak.data

import android.content.Context
import android.content.SharedPreferences
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class FavoriteRow(
    @SerialName("user_id") val userId: String,
    @SerialName("word_id") val wordId: Long,
)

// Избранные слова пользователя (таблица public.favorites, доступ только к своим строкам через RLS).
// Один экземпляр на приложение, чтобы звёздочка на карточке и экран "Избранное" видели одно состояние.
// В сборке без аккаунтов (RuStore) избранное хранится только на телефоне.
object FavoritesRepository {

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (!Features.accounts) {
            prefs = context.getSharedPreferences("favorites_local", Context.MODE_PRIVATE)
            // Порядок: последние добавленные первыми
            _ids.value = prefs!!.getString("ids", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }.toCollection(LinkedHashSet())
        }
    }

    private fun saveLocal() {
        prefs?.edit()?.putString("ids", _ids.value.joinToString(","))?.apply()
    }

    private val client = SupabaseProvider.client
    private val dictionary = DictionaryRepository()

    private val _ids = MutableStateFlow<Set<Long>>(emptySet())
    val ids: StateFlow<Set<Long>> = _ids.asStateFlow()

    private fun userId(): String? = client.auth.currentUserOrNull()?.id

    suspend fun refresh() {
        if (!Features.accounts) return
        val uid = userId() ?: run { _ids.value = emptySet(); return }
        _ids.value = client.postgrest.from("favorites").select {
            filter { eq("user_id", uid) }
            order("created_at", Order.DESCENDING)
        }.decodeList<FavoriteRow>().map { it.wordId }.toCollection(LinkedHashSet())
    }

    suspend fun loadWords(): List<DictionaryWord> {
        refresh()
        val order = _ids.value.toList()
        val words = dictionary.getWords(order).associateBy { it.id }
        return order.mapNotNull { words[it] }
    }

    // Возвращает false, если пользователь не вошёл
    suspend fun toggle(wordId: Long): Boolean {
        if (!Features.accounts) {
            _ids.value = if (wordId in _ids.value) _ids.value - wordId else LinkedHashSet(listOf(wordId)) + _ids.value
            saveLocal()
            return true
        }
        val uid = userId() ?: return false
        val table = client.postgrest.from("favorites")
        if (wordId in _ids.value) {
            _ids.value = _ids.value - wordId
            runCatching { table.delete { filter { eq("user_id", uid); eq("word_id", wordId) } } }
                .onFailure { _ids.value = _ids.value + wordId }
        } else {
            _ids.value = _ids.value + wordId
            runCatching { table.insert(FavoriteRow(uid, wordId)) }
                .onFailure { _ids.value = _ids.value - wordId }
        }
        return true
    }

    fun clear() {
        if (!Features.accounts) return        // на телефоне избранное не зависит от входа
        _ids.value = emptySet()
    }
}
