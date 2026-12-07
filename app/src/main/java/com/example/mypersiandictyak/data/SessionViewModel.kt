package com.example.mypersiandictyak.data

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import com.example.mypersiandictyak.data.local.LocalDictionary

enum class StartScreen { Loading, Onboarding, Main }

// Состояние сессии для всего приложения: вошёл ли пользователь и с какого экрана стартовать
class SessionViewModel(app: Application) : AndroidViewModel(app) {

    private val auth = AuthRepository()
    private val prefs = AppPreferences(app)

    private val _start = MutableStateFlow(StartScreen.Loading)
    val start: StateFlow<StartScreen> = _start.asStateFlow()

    private val _signedIn = MutableStateFlow(false)
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    private val _email = MutableStateFlow<String?>(null)
    val email: StateFlow<String?> = _email.asStateFlow()

    init {
        viewModelScope.launch {
            // Словарь и данные конвертера готовим заранее, пока на экране анимация загрузки
            val prepare = async(Dispatchers.IO) { runCatching { LocalDictionary.prepare(); Transliterator.loan("ا") } }
            runCatching { auth.awaitInit() }
            prepare.await()
            // "remember me" выключен — сессию с прошлого запуска не сохраняем
            if (auth.currentUser() != null && !prefs.rememberMe) auth.signOut()

            _start.value = when {
                auth.currentUser() != null -> StartScreen.Main
                prefs.onboardingSeen -> StartScreen.Main
                else -> StartScreen.Onboarding
            }
            auth.isLoggedIn.onEach { loggedIn ->
                if (loggedIn == null) return@onEach
                _signedIn.value = loggedIn
                _email.value = auth.currentUser()?.email
                if (loggedIn) {
                    prefs.onboardingSeen = true
                    runCatching { FavoritesRepository.refresh() }
                    runCatching { RolesRepository.refresh() }
                } else {
                    FavoritesRepository.clear()
                    RolesRepository.clear()
                }
            }.launchIn(viewModelScope)
        }
    }

    fun markOnboardingSeen() {
        prefs.onboardingSeen = true
    }

    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }
}
