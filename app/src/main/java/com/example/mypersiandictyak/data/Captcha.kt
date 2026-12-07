package com.example.mypersiandictyak.data

import androidx.fragment.app.FragmentActivity
import com.example.mypersiandictyak.BuildConfig
import com.example.mypersiandictyak.R
import com.hcaptcha.sdk.HCaptcha
import com.hcaptcha.sdk.HCaptchaConfig
import com.hcaptcha.sdk.HCaptchaError
import com.hcaptcha.sdk.HCaptchaException
import com.hcaptcha.sdk.HCaptchaTokenResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Капча hCaptcha против ботов. Supabase требует её при регистрации, входе по паролю, сбросе пароля
// и повторной отправке кода (вход через Google — без капчи). Каждый запрос получает новый одноразовый токен.
// Пока BuildConfig.HCAPTCHA_SITE_KEY пустой, капча выключена и токен не нужен.
object Captcha {

    private var activity = WeakReference<FragmentActivity>(null)

    val enabled get() = BuildConfig.HCAPTCHA_SITE_KEY.isNotBlank()

    // MainActivity вызывает при создании: окну капчи нужен экран, поверх которого его показать
    fun attach(a: FragmentActivity) {
        activity = WeakReference(a)
    }

    // Токен для запроса или null, если капча выключена. Отказ или ошибка капчи: AuthException с понятным текстом
    suspend fun token(): String? {
        if (!enabled) return null
        val a = activity.get() ?: throw AuthException(R.string.error_captcha)
        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val config = HCaptchaConfig.builder()
                    .siteKey(BuildConfig.HCAPTCHA_SITE_KEY)
                    .locale(Locale.getDefault().language)
                    .build()
                val client = HCaptcha.getClient(a)
                client.addOnSuccessListener { r: HCaptchaTokenResponse -> if (cont.isActive) cont.resume(r.tokenResult) }
                client.addOnFailureListener { e: HCaptchaException ->
                    if (!cont.isActive) return@addOnFailureListener
                    val res = if (e.hCaptchaError == HCaptchaError.CHALLENGE_CLOSED) R.string.error_captcha_closed else R.string.error_captcha
                    cont.resumeWithException(AuthException(res, e))
                }
                client.verifyWithHCaptcha(config)
            }
        }
    }
}
