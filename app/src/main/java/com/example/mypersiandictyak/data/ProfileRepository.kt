package com.example.mypersiandictyak.data

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Profile(
    val id: String,
    val username: String? = null,
    @SerialName("birth_date") val birthDate: String? = null, // ISO yyyy-MM-dd
    val gender: String? = null,                               // "male" / "female"
    val phone: String? = null,
    val avatar: String? = null,     // код нарисованной аватарки (AvatarSpec), фото больше нет
    val flag: String? = null,       // значок: код страны, TJ
    val country: String? = null,    // код страны
    val city: String? = null,
)

// Профиль пользователя (таблица public.profiles, строка создаётся триггером при регистрации)
class ProfileRepository {

    private val client = SupabaseProvider.client

    suspend fun load(): Profile? {
        val user = client.auth.currentUserOrNull() ?: return null
        return client.postgrest.from("profiles").select {
            filter { eq("id", user.id) }
        }.decodeSingleOrNull<Profile>() ?: Profile(id = user.id)
    }

    suspend fun save(profile: Profile) {
        client.postgrest.from("profiles").upsert(profile)
    }
}
