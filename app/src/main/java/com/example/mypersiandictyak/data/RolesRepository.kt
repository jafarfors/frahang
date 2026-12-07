package com.example.mypersiandictyak.data

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Две роли. Отправлять (обращения, слова, правки, задания) может только superadmin, user читает словарь
// и может подать заявку на superadmin. Прежняя роль admin убрана миграцией 000010.
enum class Role(val key: String) {
    USER("user"), SUPERADMIN("superadmin");

    val canPropose get() = this == SUPERADMIN

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: USER
    }
}

// Строка истории отправок (sent_history). status: pending, approved, fixed, rejected
@Serializable
data class SentItem(
    val id: Long,
    val kind: String,
    @SerialName("word_id") val wordId: Long? = null,
    val topic: String? = null,
    @SerialName("persian_la") val persianLa: String? = null,
    @SerialName("persian_fa") val persianFa: String? = null,
    val status: String = "pending",
    @SerialName("created_at") val createdAt: String = "",
) {
    val pending get() = status == "pending"
}

@Serializable
private data class CheckRow(@SerialName("word_id") val wordId: Long)

@Serializable
data class RoleRequestInfo(@SerialName("wanted_role") val wantedRole: String, @SerialName("created_at") val createdAt: String? = null)

// Ответ my_status(): всё, что считает сервер
@Serializable
data class RoleStatus(
    @SerialName("role") val roleKey: String = "user",
    val limit: Int = 20,
    val left: Int = 20,
    val request: RoleRequestInfo? = null,
    val unread: Int = 0,
) {
    val role get() = Role.of(roleKey)
}

@Serializable
data class AppNotification(
    val id: Long,
    val body: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("read_at") val readAt: String? = null,
)

// Строка рейтинга. me: это сам пользователь
@Serializable
data class RatingRow(
    val place: Int,
    val username: String = "",
    val points: Int = 0,
    val me: Boolean = false,
    val avatar: String? = null,
    val flag: String? = null,
)

// Ответ leaderboard(): снимок рейтинга (обновляется раз в сутки) и свои баллы на эту минуту
@Serializable
data class Rating(
    @SerialName("updated_at") val updatedAt: String? = null,
    val users: Int = 0,
    val top: List<RatingRow> = emptyList(),
    @SerialName("my_place") val myPlace: Int? = null,
    @SerialName("my_points") val myPoints: Int = 0,
    @SerialName("my_sent") val mySent: Int = 0,
    @SerialName("my_accepted") val myAccepted: Int = 0,
)

// Темы сообщения об ошибке, как в функции submit_report
enum class ReportTopic(val key: String) {
    NOT_IRANIAN("not_iranian"), IRANIAN("iranian"), TRANSLATION("translation"),
    SPELLING("spelling"), EXAMPLE("example"), DUPLICATE("duplicate"), OTHER("other")
}

// Ошибки, которые возвращает сервер (raise exception в миграции 000007)
enum class RoleError {
    LIMIT, COMMENT_REQUIRED, ALREADY_SENT, DUPLICATE, SPELLING, TOO_LONG, MISSING_FIELDS, NO_CHANGE,
    FORBIDDEN, SEATS_FULL, BAD_ROLE, BAD_REQUEST, NO_WORD, TOO_SHORT, NOT_SIGNED_IN, NETWORK, NOT_READY;
}

class RoleException(val error: RoleError, val column: String? = null) : Exception(error.name)

// Роли, обращения и уведомления. Все проверки (права, лимиты, места) делает сервер, приложение только показывает.
object RolesRepository {

    private val client = SupabaseProvider.client

    private val _status = MutableStateFlow<RoleStatus?>(null)
    val status: StateFlow<RoleStatus?> = _status.asStateFlow()

    // Что пользователь уже отправлял: история с решениями и слова, отмеченные «верно».
    // Хранится на сервере, поэтому после переустановки приложения тоже видна
    private val _history = MutableStateFlow<List<SentItem>>(emptyList())
    val history: StateFlow<List<SentItem>> = _history.asStateFlow()
    private val _checked = MutableStateFlow<Set<Long>>(emptySet())
    val checked: StateFlow<Set<Long>> = _checked.asStateFlow()

    suspend fun refresh(): RoleStatus? {
        if (client.auth.currentUserOrNull() == null) {
            clear()
            return null
        }
        runCatching { refreshHistory() }
        return call { client.postgrest.rpc("my_status").decodeAs<RoleStatus>() }.also { _status.value = it }
    }

    suspend fun refreshHistory() {
        if (client.auth.currentUserOrNull() == null) return
        _history.value = client.postgrest.from("sent_history").select {
            order("created_at", Order.DESCENDING)
            limit(1000)
        }.decodeList<SentItem>()
        _checked.value = client.postgrest.from("word_checks").select(Columns.list("word_id")) {
            limit(5000)
        }.decodeList<CheckRow>().map { it.wordId }.toSet()
    }

    // Правка или удаление этого слова ещё на проверке: вторую не отправить
    fun pendingEdit(wordId: Long): SentItem? = _history.value.firstOrNull { it.wordId == wordId && it.pending && (it.kind == "edit" || it.kind == "delete") }

    // Последняя отправка про это слово (любая), для подписи в карточке
    fun lastFor(wordId: Long): SentItem? = _history.value.firstOrNull { it.wordId == wordId }

    fun reportSent(wordId: Long, topic: ReportTopic) = _history.value.any { it.kind == "report" && it.wordId == wordId && it.topic == topic.key }

    // Это новое слово пользователь уже предлагал
    fun newSent(la: String?, fa: String?): SentItem? = _history.value.firstOrNull { h ->
        h.kind == "new" && ((la != null && h.persianLa.equals(la, ignoreCase = true)) || (fa != null && h.persianFa == fa))
    }

    fun clear() {
        _status.value = null
        _history.value = emptyList()
        _checked.value = emptySet()
    }

    suspend fun submitReport(wordId: Long, topic: ReportTopic, comment: String) = after {
        client.postgrest.rpc("submit_report", buildJsonObject {
            put("p_word_id", wordId)
            put("p_topic", topic.key)
            put("p_comment", comment.trim())
        })
    }

    // kind: new, edit, delete. fields: {столбец: строка | список | null}
    suspend fun submitProposal(kind: String, wordId: Long?, fields: JsonObject?, comment: String) = after {
        client.postgrest.rpc("submit_proposal", buildJsonObject {
            put("p_kind", kind)
            put("p_word_id", wordId)
            put("p_fields", fields ?: JsonObject(emptyMap()))
            put("p_comment", comment.trim())
        })
    }

    // Задание «Проверить слово»: слово выглядит верным
    suspend fun submitCheck(wordId: Long) = after {
        client.postgrest.rpc("submit_check", buildJsonObject { put("p_word_id", wordId) })
    }

    suspend fun leaderboard(): Rating = call { client.postgrest.rpc("leaderboard").decodeAs<Rating>() }

    suspend fun submitRoleRequest(fullName: String, profession: String, level: String, motivation: String, contact: String) = after {
        client.postgrest.rpc("submit_role_request", buildJsonObject {
            put("p_role", Role.SUPERADMIN.key)
            put("p_full_name", fullName.trim())
            put("p_profession", profession.trim())
            put("p_level", level)
            put("p_motivation", motivation.trim())
            put("p_contact", contact.trim())
        })
    }

    suspend fun notifications(): List<AppNotification> = call {
        client.postgrest.from("notifications").select {
            order("created_at", Order.DESCENDING)
            limit(50)
        }.decodeList<AppNotification>()
    }

    suspend fun markNotificationsRead() {
        call { client.postgrest.rpc("mark_notifications_read") }
        _status.value = _status.value?.copy(unread = 0)
    }

    // После действия сервер пересчитал лимит: обновляем статус
    private suspend fun after(block: suspend () -> Unit) {
        call { block() }
        runCatching { refresh() }
    }

    private suspend fun <T> call(block: suspend () -> T): T = try {
        block()
    } catch (e: RestException) {
        throw parse(e.error + " " + (e.message ?: ""))
    } catch (e: RoleException) {
        throw e
    } catch (e: Exception) {
        throw RoleException(RoleError.NETWORK)
    }

    private fun parse(message: String): RoleException {
        val code = Regex("""\b(limit|comment_required|already_sent|duplicate|spelling|too_long|missing_fields|no_change|forbidden|seats_full|bad_role|bad_request|bad_fields|no_word|too_short|not_signed_in)(?::([a-z_]+))?""")
            .find(message)
            // Функции на сервере ещё нет: миграция не применена
            ?: return RoleException(if ("PGRST202" in message || "Could not find the function" in message) RoleError.NOT_READY else RoleError.NETWORK)
        val error = when (code.groupValues[1]) {
            "bad_fields" -> RoleError.BAD_REQUEST
            else -> RoleError.valueOf(code.groupValues[1].uppercase())
        }
        return RoleException(error, code.groupValues[2].ifEmpty { null })
    }
}

// Поля предложения в JSON для сервера
fun proposalFields(values: Map<String, Any?>): JsonObject = buildJsonObject {
    values.forEach { (k, v) ->
        when (v) {
            null -> put(k, null as String?)
            is String -> put(k, v.ifBlank { null })
            is List<*> -> put(k, kotlinx.serialization.json.JsonArray(v.map { kotlinx.serialization.json.JsonPrimitive(it as String) }))
            is JsonElement -> put(k, v)
        }
    }
}
