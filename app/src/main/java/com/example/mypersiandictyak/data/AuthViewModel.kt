package com.example.mypersiandictyak.data

import android.content.Context
import com.example.mypersiandictyak.R
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AuthUiState(
    val loading: Boolean = false,
    val errorRes: Int? = null,
    val infoRes: Int? = null,
)

// Общая ViewModel для экранов авторизации. Каждое действие сообщает об успехе через onSuccess,
// а ошибку кладёт в state — экран показывает её под формой.
class AuthViewModel : ViewModel() {

    private val repository = AuthRepository()

    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    fun isSignedIn(): Boolean = repository.currentUser() != null

    fun clearMessages() {
        _state.value = _state.value.copy(errorRes = null, infoRes = null)
    }

    private fun run(action: suspend () -> Result<Unit>, infoRes: Int? = null, onSuccess: () -> Unit) {
        if (_state.value.loading) return
        viewModelScope.launch {
            _state.value = AuthUiState(loading = true)
            val result = action()
            _state.value = AuthUiState(
                errorRes = (result.exceptionOrNull() as? AuthException)?.messageRes
                    ?: result.exceptionOrNull()?.let { R.string.error_unknown },
                infoRes = if (result.isSuccess) infoRes else null
            )
            if (result.isSuccess) {
                if (repository.currentUser() != null) runCatching { FavoritesRepository.refresh() }
                onSuccess()
            }
        }
    }

    fun signIn(email: String, password: String, onSuccess: () -> Unit) =
        run({ repository.signIn(email, password) }, onSuccess = onSuccess)

    fun signUp(username: String, email: String, password: String, onSuccess: () -> Unit) =
        run({ repository.signUp(email, password, username) }, onSuccess = onSuccess)

    fun verifySignUpCode(email: String, code: String, onSuccess: () -> Unit) =
        run({ repository.verifySignUpCode(email, code) }, onSuccess = onSuccess)

    fun resendSignUpCode(email: String) =
        run({ repository.resendSignUpCode(email) }, infoRes = R.string.code_resent) {}

    fun sendResetCode(email: String, onSuccess: () -> Unit) =
        run({ repository.sendResetCode(email) }, onSuccess = onSuccess)

    fun resendResetCode(email: String) =
        run({ repository.sendResetCode(email) }, infoRes = R.string.code_resent) {}

    fun verifyResetCode(email: String, code: String, onSuccess: () -> Unit) =
        run({ repository.verifyResetCode(email, code) }, onSuccess = onSuccess)

    fun updatePassword(password: String, onSuccess: () -> Unit) =
        run({ repository.updatePassword(password) }, onSuccess = onSuccess)

    fun signInWithGoogle(context: Context, onSuccess: () -> Unit) =
        run({ repository.signInWithGoogle(context) }, onSuccess = onSuccess)

    fun showError(res: Int) {
        _state.value = AuthUiState(errorRes = res)
    }
}
