package com.example.mypersiandictyak.screens.auth

import com.example.mypersiandictyak.ui.theme.Fr
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.AuthViewModel
import com.example.mypersiandictyak.ui.components.AuthDimens
import com.example.mypersiandictyak.ui.components.AuthScaffold
import com.example.mypersiandictyak.ui.components.AuthTitle
import com.example.mypersiandictyak.ui.components.FormMessage
import com.example.mypersiandictyak.ui.components.PillTextField
import com.example.mypersiandictyak.ui.components.PrimaryButton
import com.example.mypersiandictyak.ui.components.isValidEmail

// Макет всех трёх экранов: верх карточки на 849 из 2340 px

@Composable
fun ForgotPasswordScreen(
    onBack: () -> Unit,
    onClose: () -> Unit,
    onCodeSent: (email: String) -> Unit,
    vm: AuthViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf("") }
    var localError by remember { mutableStateOf<Int?>(null) }

    fun submit() {
        localError = if (isValidEmail(email)) null else R.string.error_email_invalid
        if (localError == null) vm.sendResetCode(email) { onCodeSent(email.trim()) }
    }

    AuthScaffold(
        onBack = onBack,
        onClose = onClose,
        bottom = {}
    ) {
        AuthTitle(stringResource(R.string.forgot_password_title), stringResource(R.string.forgot_password_text))
        Spacer(Modifier.height(32.dp))
        PillTextField(
            value = email,
            onValueChange = { email = it; localError = null },
            placeholder = stringResource(R.string.hint_email),
            leadingIcon = Icons.Rounded.Email,
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Done,
            onImeAction = ::submit,
            isError = localError != null
        )
        Spacer(Modifier.height(AuthDimens.FieldGap))
        PrimaryButton(stringResource(R.string.continue_btn), onClick = ::submit, loading = state.loading)
        FormMessage(errorRes = localError ?: state.errorRes)
    }
}

@Composable
fun ResetPasswordScreen(
    onBack: () -> Unit,
    onClose: () -> Unit,
    onDone: () -> Unit,
    vm: AuthViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var localError by remember { mutableStateOf<Int?>(null) }

    fun submit() {
        localError = when {
            password.length < 6 -> R.string.error_password_short
            password != confirm -> R.string.error_passwords_differ
            else -> null
        }
        if (localError == null) vm.updatePassword(password, onDone)
    }

    AuthScaffold(
        onBack = onBack,
        onClose = onClose,
        bottom = {}
    ) {
        AuthTitle(stringResource(R.string.reset_title), stringResource(R.string.reset_text))
        Spacer(Modifier.height(32.dp))
        PillTextField(
            value = password,
            onValueChange = { password = it; localError = null },
            placeholder = stringResource(R.string.hint_new_password),
            leadingIcon = Icons.Rounded.Lock,
            isPassword = true,
            isError = localError == R.string.error_password_short
        )
        Spacer(Modifier.height(AuthDimens.FieldGap))
        PillTextField(
            value = confirm,
            onValueChange = { confirm = it; localError = null },
            placeholder = stringResource(R.string.hint_confirm_password),
            leadingIcon = Icons.Rounded.Lock,
            isPassword = true,
            imeAction = ImeAction.Done,
            onImeAction = ::submit,
            isError = localError == R.string.error_passwords_differ
        )
        Spacer(Modifier.height(AuthDimens.FieldGap))
        PrimaryButton(stringResource(R.string.reset_password_btn), onClick = ::submit, loading = state.loading)
        FormMessage(errorRes = localError ?: state.errorRes)
    }
}

@Composable
fun ResetSuccessScreen(
    fromProfile: Boolean,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onContinue: () -> Unit,
) {
    AuthScaffold(
        onBack = onBack,
        onClose = onClose,
        bottom = {}
    ) {
        AuthTitle(
            stringResource(R.string.reset_success_title),
            stringResource(if (fromProfile) R.string.change_password_success_text else R.string.reset_success_text)
        )
        Spacer(Modifier.height(24.dp))
        // 364 px → 121 dp
        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Fr.colors.text, modifier = Modifier.size(120.dp))
        Spacer(Modifier.height(24.dp))
        // После сброса пароль уже обновлён и пользователь вошёл — кнопка ведёт в приложение
        PrimaryButton(
            stringResource(if (fromProfile) R.string.ok else R.string.continue_btn),
            onClick = onContinue
        )
    }
}
