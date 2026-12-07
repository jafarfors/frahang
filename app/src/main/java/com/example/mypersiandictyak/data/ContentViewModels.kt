package com.example.mypersiandictyak.data

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "Frahang"

sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>
    data class Ready<T>(val data: T) : LoadState<T>
    data object Failed : LoadState<Nothing>
}

// ── Карточка слова ───────────────────────────────────────────────────────────
class WordViewModel(savedState: SavedStateHandle) : ViewModel() {
    private val wordId: Long = checkNotNull(savedState["id"])
    private val repository = DictionaryRepository()

    private val _word = MutableStateFlow<LoadState<DictionaryWord>>(LoadState.Loading)
    val word: StateFlow<LoadState<DictionaryWord>> = _word.asStateFlow()

    val isFavorite: StateFlow<Boolean> = FavoritesRepository.ids
        .map { wordId in it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, wordId in FavoritesRepository.ids.value)

    init { load() }

    fun load() {
        _word.value = LoadState.Loading
        viewModelScope.launch {
            _word.value = runCatching { repository.getWord(wordId) }
                .fold({ LoadState.Ready(it) }, { LoadState.Failed })
        }
    }

    // onNeedLogin вызывается, если гость нажал на звёздочку
    fun toggleFavorite(onNeedLogin: () -> Unit) {
        viewModelScope.launch {
            if (!FavoritesRepository.toggle(wordId)) onNeedLogin()
        }
    }
}

// ── Избранное ────────────────────────────────────────────────────────────────
class FavoritesViewModel : ViewModel() {
    private val _words = MutableStateFlow<LoadState<List<DictionaryWord>>>(LoadState.Loading)
    val words: StateFlow<LoadState<List<DictionaryWord>>> = _words.asStateFlow()

    fun load() {
        viewModelScope.launch {
            if (_words.value !is LoadState.Ready) _words.value = LoadState.Loading
            _words.value = runCatching { FavoritesRepository.loadWords() }
                .fold({ LoadState.Ready(it) }, { LoadState.Failed })
        }
    }
}

// ── Профиль ──────────────────────────────────────────────────────────────────
data class ProfileUiState(
    val profile: Profile? = null,
    val email: String = "",
    val favoritesCount: Int = 0,
    val loading: Boolean = true,
    val saving: Boolean = false,
    val error: Boolean = false,
    val deleteFailed: Boolean = false,
)

class ProfileViewModel : ViewModel() {
    private val repository = ProfileRepository()
    private val auth = AuthRepository()

    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            val user = auth.currentUser()
            val profile = runCatching { repository.load() }.getOrNull()
            runCatching { FavoritesRepository.refresh() }
            _state.value = ProfileUiState(
                profile = profile?.let { if (it.username == null) it.copy(username = user?.username) else it },
                email = user?.email.orEmpty(),
                favoritesCount = FavoritesRepository.ids.value.size,
                loading = false,
                error = profile == null && user != null,
            )
        }
    }

    fun update(transform: (Profile) -> Profile) {
        val current = _state.value.profile ?: return
        val updated = transform(current)
        _state.value = _state.value.copy(profile = updated, saving = true)
        viewModelScope.launch {
            val ok = runCatching { repository.save(updated) }
                .onFailure { Log.w(TAG, "profile save failed", it) }
                .isSuccess
            _state.value = if (ok) _state.value.copy(saving = false)
            else _state.value.copy(profile = current, saving = false, error = true)
        }
    }

    fun deleteAccount(onDone: () -> Unit) {
        _state.value = _state.value.copy(saving = true)
        viewModelScope.launch {
            auth.deleteAccount()
                .onSuccess {
                    FavoritesRepository.clear()
                    RolesRepository.clear()
                    _state.value = ProfileUiState(loading = false)
                    onDone()
                }
                .onFailure {
                    Log.w(TAG, "account delete failed", it)
                    _state.value = _state.value.copy(saving = false, deleteFailed = true)
                }
        }
    }

    fun dismissError() {
        _state.value = _state.value.copy(error = false, deleteFailed = false)
    }

    fun signOut(onDone: () -> Unit) {
        viewModelScope.launch {
            auth.signOut()
            FavoritesRepository.clear()
            RolesRepository.clear()
            onDone()
        }
    }
}
