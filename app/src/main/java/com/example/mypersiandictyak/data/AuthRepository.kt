package com.example.mypersiandictyak.data

import io.github.jan.supabase.storage.storage
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.auth.SignOutScope
import android.content.Context
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.mypersiandictyak.BuildConfig
import com.example.mypersiandictyak.R
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.auth.user.UserInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.security.MessageDigest
import java.util.UUID

data class AuthUser(val id: String, val email: String, val username: String?)

// Ошибка с текстом из ресурсов, чтобы показывать её на выбранном языке
class AuthException(val messageRes: Int, cause: Throwable? = null) : Exception(cause)

class AuthRepository {

    private val auth = SupabaseProvider.client.auth

    val isLoggedIn: Flow<Boolean?> = auth.sessionStatus.map {
        when (it) {
            is SessionStatus.Authenticated -> true
            is SessionStatus.NotAuthenticated -> false
            else -> null // ещё загружается
        }
    }

    suspend fun awaitInit() = auth.awaitInitialization()

    fun currentUser(): AuthUser? = auth.currentUserOrNull()?.toAuthUser()

    suspend fun signUp(email: String, password: String, username: String) = call {
        val captcha = Captcha.token()
        auth.signUpWith(Email) {
            this.email = email.trim()
            this.password = password
            data = buildJsonObject { put("username", username.trim()) }
            captchaToken = captcha
        }
    }

    suspend fun signIn(email: String, password: String) = call {
        val captcha = Captcha.token()
        auth.signInWith(Email) {
            this.email = email.trim()
            this.password = password
            captchaToken = captcha
        }
    }

    suspend fun verifySignUpCode(email: String, code: String) = call {
        auth.verifyEmailOtp(type = OtpType.Email.SIGNUP, email = email.trim(), token = code)
    }

    suspend fun resendSignUpCode(email: String) = call {
        auth.resendEmail(OtpType.Email.SIGNUP, email.trim(), captchaToken = Captcha.token())
    }

    // Сброс пароля: письмо с кодом → ввод кода (входим в аккаунт) → новый пароль
    suspend fun sendResetCode(email: String) = call {
        auth.resetPasswordForEmail(email.trim(), captchaToken = Captcha.token())
    }

    suspend fun verifyResetCode(email: String, code: String) = call {
        auth.verifyEmailOtp(type = OtpType.Email.RECOVERY, email = email.trim(), token = code)
    }

    suspend fun updatePassword(newPassword: String) = call {
        auth.updateUser { password = newPassword }
    }

    suspend fun signInWithGoogle(context: Context) = call {
        // nonce защищает от повторного использования токена
        val rawNonce = UUID.randomUUID().toString()
        val hashedNonce = MessageDigest.getInstance("SHA-256")
            .digest(rawNonce.toByteArray())
            .joinToString("") { "%02x".format(it) }

        // Вариант для кнопки: полное окно Google, где можно выбрать или добавить аккаунт.
        // GetGoogleIdOption (всплывающая подсказка) часто отвечает "нет аккаунта", хотя он есть
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID)
            .setNonce(hashedNonce)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val result = CredentialManager.create(context).getCredential(context, request)
        val google = GoogleIdTokenCredential.createFrom(result.credential.data)

        auth.signInWith(IDToken) {
            idToken = google.idToken
            provider = Google
            nonce = rawNonce
        }
    }

    // Удаление аккаунта по просьбе пользователя: сервер удаляет его и все его данные (миграция 000011).
    // Старое фото из Storage удаляем заранее, если оно было. Потом выходим только на этом телефоне
    suspend fun deleteAccount(): Result<Unit> = call {
        val uid = auth.currentUserOrNull()?.id ?: error("not signed in")
        runCatching { SupabaseProvider.client.storage.from("avatars").delete("$uid/avatar.jpg") }
        SupabaseProvider.client.postgrest.rpc("delete_my_account")
        runCatching { auth.signOut(SignOutScope.LOCAL) }
    }

    suspend fun signOut() {
        runCatching { auth.signOut() }
    }

    private inline fun call(block: () -> Unit): Result<Unit> =
        try {
            block()
            Result.success(Unit)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: AuthException) {
            Result.failure(e)                   // капча: текст уже выбран
        } catch (e: Exception) {
            Result.failure(AuthException(mapError(e), e))
        }

    private fun mapError(e: Exception): Int {
        if (e is GetCredentialCancellationException) return R.string.error_google_cancelled
        if (e is NoCredentialException) return R.string.error_google_no_account
        if (e is GetCredentialException) {
            Log.w("Frahang", "google sign-in failed: ${e.type}", e)
            return R.string.error_google_failed
        }
        val text = (e.message ?: "").lowercase()
        return when {
            "captcha" in text -> R.string.error_captcha
            "invalid login credentials" in text || "invalid_credentials" in text -> R.string.error_invalid_credentials
            "email_address_invalid" in text || "email address" in text && "is invalid" in text -> R.string.error_email_invalid
            "email not confirmed" in text || "email_not_confirmed" in text -> R.string.error_email_not_confirmed
            "already registered" in text || "user_already_exists" in text -> R.string.error_user_exists
            "password should be" in text || "weak_password" in text -> R.string.error_weak_password
            "token has expired" in text || "otp_expired" in text || "invalid" in text && "otp" in text -> R.string.error_bad_code
            "rate limit" in text || "over_email_send_rate_limit" in text || "security purposes" in text -> R.string.error_rate_limit
            "timed out" in text || "timeout" in text -> R.string.error_timeout
            "unable to resolve host" in text || "failed to connect" in text -> R.string.error_network
            else -> R.string.error_unknown
        }
    }

    private fun UserInfo.toAuthUser() = AuthUser(
        id = id,
        email = email.orEmpty(),
        username = userMetadata?.get("username")?.jsonPrimitive?.content
            ?: userMetadata?.get("full_name")?.jsonPrimitive?.content
    )
}
