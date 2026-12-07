package com.example.mypersiandictyak.screens.auth

import com.example.mypersiandictyak.ui.theme.Fr
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.mypersiandictyak.data.Features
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
fun SignUpScreen(
    onBack: () -> Unit,
    onClose: () -> Unit,
    onCodeSent: (email: String) -> Unit,
    onSignedIn: () -> Unit,
    onSignIn: () -> Unit,
    vm: AuthViewModel = viewModel(),
) {
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()

    var username by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var agreed by rememberSaveable { mutableStateOf(false) }
    var showPolicy by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<Int?>(null) }

    fun submit() {
        localError = when {
            username.isBlank() -> R.string.error_username_empty
            !isValidEmail(email) -> R.string.error_email_invalid
            password.length < 6 -> R.string.error_password_short
            !agreed -> R.string.error_accept_policy
            else -> null
        }
        if (localError == null) {
            vm.signUp(username, email, password) {
                // Если в Supabase выключено подтверждение почты, сессия появляется сразу
                if (vm.isSignedIn()) onSignedIn() else onCodeSent(email.trim())
            }
        }
    }

    // Макет: верх карточки на 434 из 2340 px
    AuthScaffold(
        onBack = onBack,
        onClose = onClose,
        bottom = {
            PrimaryButton(stringResource(R.string.sign_up), onClick = ::submit, loading = state.loading)
            Spacer(Modifier.height(20.dp))
            GoogleSignInBlock(onClick = { vm.signInWithGoogle(context, onSignedIn) }, enabled = !state.loading)
        }
    ) {
        AuthTitle(stringResource(R.string.register), stringResource(R.string.create_account))
        Spacer(Modifier.height(24.dp))

        PillTextField(
            value = username,
            onValueChange = { username = it; localError = null },
            placeholder = stringResource(R.string.hint_username),
            leadingIcon = Icons.Rounded.Person,
            isError = localError == R.string.error_username_empty
        )
        Spacer(Modifier.height(AuthDimens.FieldGap))
        PillTextField(
            value = email,
            onValueChange = { email = it; localError = null },
            placeholder = stringResource(R.string.hint_email),
            leadingIcon = Icons.Rounded.Email,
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
            isError = localError == R.string.error_password_short
        )
        Spacer(Modifier.height(14.dp))

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RoundCheck(checked = agreed, onCheckedChange = { agreed = it; localError = null }) {
                Text(
                    stringResource(R.string.agree_with),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Light),
                    color = Fr.colors.label
                )
            }
            TextLink(stringResource(R.string.privacy_policy), onClick = { showPolicy = true })
        }

        FormMessage(errorRes = localError ?: state.errorRes)

        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.have_account), style = MaterialTheme.typography.bodyMedium, color = Fr.colors.text)
            TextLink(stringResource(R.string.sign_in_link), onClick = onSignIn)
        }
    }

    if (showPolicy) PrivacyPolicyDialog(onDismiss = { showPolicy = false })
}

@Composable
fun PrivacyPolicyDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
        title = { Text(stringResource(R.string.privacy_policy_title)) },
        text = { Text(stringResource(if (Features.accounts) R.string.privacy_policy_text else R.string.privacy_policy_text_offline)) },
    )
}
