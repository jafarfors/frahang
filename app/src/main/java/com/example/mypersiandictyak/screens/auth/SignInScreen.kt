package com.example.mypersiandictyak.screens.auth

import com.example.mypersiandictyak.ui.theme.Fr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.AppPreferences
import com.example.mypersiandictyak.data.AuthViewModel
import com.example.mypersiandictyak.ui.components.AuthDimens
import com.example.mypersiandictyak.ui.components.AuthScaffold
import com.example.mypersiandictyak.ui.components.AuthTitle
import com.example.mypersiandictyak.ui.components.FormMessage
import com.example.mypersiandictyak.ui.components.PillTextField
import com.example.mypersiandictyak.ui.components.PrimaryButton
import com.example.mypersiandictyak.ui.components.RoundCheck
import com.example.mypersiandictyak.ui.components.TextLink
import com.example.mypersiandictyak.ui.components.isValidEmail

@Composable
fun SignInScreen(
    onBack: () -> Unit,
    onClose: () -> Unit,
    onSignedIn: () -> Unit,
    onSignUp: () -> Unit,
    onForgotPassword: () -> Unit,
    vm: AuthViewModel = viewModel(),
) {
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val state by vm.state.collectAsStateWithLifecycle()

    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var remember by rememberSaveable { mutableStateOf(prefs.rememberMe) }
    var localError by remember { mutableStateOf<Int?>(null) }

    fun submit() {
        localError = when {
            !isValidEmail(email) -> R.string.error_email_invalid
            password.isEmpty() -> R.string.error_password_empty
            else -> null
        }
        if (localError == null) {
            prefs.rememberMe = remember
            vm.signIn(email, password, onSignedIn)
        }
    }

    // Макет: верх карточки на 707 из 2340 px
    AuthScaffold(
        onBack = onBack,
        onClose = onClose,
        bottom = {
            PrimaryButton(stringResource(R.string.sign_in), onClick = ::submit, loading = state.loading)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.no_account), style = MaterialTheme.typography.bodyMedium, color = Fr.colors.text)
            TextLink(stringResource(R.string.sign_up_link), onClick = onSignUp)
        }
    ) {
        AuthTitle(stringResource(R.string.welcome_back), stringResource(R.string.login_to_account))
        Spacer(Modifier.height(36.dp))

        PillTextField(
            value = email,
            onValueChange = { email = it; localError = null },
            placeholder = stringResource(R.string.hint_email),
            leadingIcon = Icons.Rounded.Person,
            keyboardType = KeyboardType.Email,
            isError = localError == R.string.error_email_invalid
        )
        Spacer(Modifier.height(AuthDimens.FieldGap))
        PillTextField(
            value = password,
            onValueChange = { password = it; localError = null },
            placeholder = stringResource(R.string.hint_password),
            leadingIcon = Icons.Rounded.Lock,
            isPassword = true,
            imeAction = ImeAction.Done,
            onImeAction = ::submit,
            isError = localError == R.string.error_password_empty
        )
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RoundCheck(checked = remember, onCheckedChange = { remember = it }) {
                Text(
                    stringResource(R.string.remember_me),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Light),
                    color = Fr.colors.label
                )
            }
            TextLink(stringResource(R.string.forgot_password_link), onClick = onForgotPassword, underline = false)
        }

        FormMessage(errorRes = localError ?: state.errorRes)

        Spacer(Modifier.height(16.dp))
        GoogleSignInBlock(onClick = { vm.signInWithGoogle(context, onSignedIn) }, enabled = !state.loading)
    }
}
