package com.example.mypersiandictyak.data

import com.example.mypersiandictyak.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.Dns
import java.net.Inet4Address
import kotlin.time.Duration.Companion.seconds

// Supabase стоит за Cloudflare и отдаёт и IPv4, и IPv6. Если IPv6 в сети сломан
// (эмулятор, часть мобильных операторов), запрос висит до таймаута. Пробуем IPv4 первым.
private object Ipv4FirstDns : Dns {
    override fun lookup(hostname: String) =
        Dns.SYSTEM.lookup(hostname).sortedBy { if (it is Inet4Address) 0 else 1 }
}

// Единственный клиент Supabase на всё приложение (раньше их было два: Retrofit и supabase-kt)
object SupabaseProvider {
    val client: SupabaseClient by lazy {
        createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            supabaseKey = BuildConfig.SUPABASE_ANON_KEY
        ) {
            httpEngine = OkHttp.create { config { dns(Ipv4FirstDns) } }
            // По умолчанию 10 с — мало для регистрации: сервер в это время отправляет письмо
            requestTimeout = 30.seconds
            install(Auth)
            install(Postgrest)
            install(Storage)
        }
    }
}
