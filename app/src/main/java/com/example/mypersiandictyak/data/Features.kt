package com.example.mypersiandictyak.data

import com.example.mypersiandictyak.BuildConfig

// Что есть в этой сборке. play: аккаунты, вклад в словарь, рейтинг. rustore: без аккаунтов, избранное на телефоне
object Features {
    // Без адреса Supabase (публичная сборка без local.properties) аккаунтов нет: только словарь на телефоне
    val server: Boolean = BuildConfig.SUPABASE_URL.isNotBlank()
    val accounts: Boolean = BuildConfig.ACCOUNTS && server
}
