package com.example.mypersiandictyak

import com.example.mypersiandictyak.data.AppSettings
import android.app.Application
import com.example.mypersiandictyak.data.local.DictionarySync
import com.example.mypersiandictyak.data.Transliterator
import com.example.mypersiandictyak.data.FavoritesRepository
import com.example.mypersiandictyak.data.local.LocalDictionary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FrahangApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        LocalDictionary.init(this)
        Transliterator.init(this)
        FavoritesRepository.init(this)
        AppSettings.init(this)
        appScope.launch { DictionarySync.syncIfDue(this@FrahangApp) }
    }
}
