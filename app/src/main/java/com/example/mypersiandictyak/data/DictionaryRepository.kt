package com.example.mypersiandictyak.data

import com.example.mypersiandictyak.data.local.LocalDictionary

// Поиск и чтение слов — из словаря внутри приложения, без запросов к Supabase.
// Изменения на сервере докачивает DictionarySync.
class DictionaryRepository {

    suspend fun search(query: String, page: Int, pageSize: Int = PAGE_SIZE): List<DictionaryWord> =
        LocalDictionary.search(query, limit = pageSize, offset = page * pageSize)

    suspend fun getWord(id: Long): DictionaryWord =
        LocalDictionary.getWord(id) ?: error("word $id not found")

    suspend fun getWords(ids: List<Long>): List<DictionaryWord> = LocalDictionary.getWords(ids)

    companion object {
        const val PAGE_SIZE = 40
    }
}
