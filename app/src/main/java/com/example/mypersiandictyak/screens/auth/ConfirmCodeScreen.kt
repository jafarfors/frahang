package com.example.mypersiandictyak.screens.auth

import com.example.mypersiandictyak.ui.theme.Fr
import android.content.ClipboardManager
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.IconButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.AuthViewModel
import com.example.mypersiandictyak.nav.CodePurpose
import com.example.mypersiandictyak.ui.components.AuthDimens
import com.example.mypersiandictyak.ui.components.AuthScaffold
import com.example.mypersiandictyak.ui.components.FormMessage
import com.example.mypersiandictyak.ui.components.PrimaryButton
import com.example.mypersiandictyak.ui.components.TextLink

private const val MAX_CODE = 8 // Supabase присылает 6-значный код (в новых проектах бывает 8)

@Composable
fun ConfirmCodeScreen(
    email: String,
    purpose: CodePurpose,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onConfirmed: () -> Unit,
    vm: AuthViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var code by rememberSaveable { mutableStateOf("") }
    var localError by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current

    fun submit() {
        if (code.length < 6) {
            localError = R.string.error_code_length
            return
        }
        localError = null
        when (purpose) {
            CodePurpose.SIGN_UP -> vm.verifySignUpCode(email, code, onConfirmed)
            CodePurpose.RESET_PASSWORD -> vm.verifyResetCode(email, code, onConfirmed)
        }
    }

    // Код из буфера обмена: берём сами цифры, даже если скопирован весь текст письма
    fun paste() {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        val pasted = codeFromText(text)
        vm.clearMessages()
        if (pasted == null) {
            localError = R.string.error_paste_no_code
        } else {
            localError = null
            code = pasted
        }
    }

    // Макет: верх карточки на 849 из 2340 px. Здесь чуть выше (0.30), иначе клавиатура
    // не помещается на телефонах ниже 780 dp.
    AuthScaffold(
        onBack = onBack,
        onClose = onClose,
        bottom = {
            NumericKeyboard(
                onDigit = { d -> if (code.length < MAX_CODE) code += d; localError = null; vm.clearMessages() },
                onDelete = { code = code.dropLast(1) },
                onPaste = ::paste
            )
        }
    ) {
        Text(
            text = buildAnnotatedString {
                val full = stringResource(R.string.enter_code_title)
                // В макете слово "E-mail" выделено жирным
                val boldWord = "E-mail"
                val i = full.indexOf(boldWord)
                if (i >= 0) {
                    append(full.substring(0, i))
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(boldWord) }
                    append(full.substring(i + boldWord.length))
                } else append(full)
            },
            style = MaterialTheme.typography.headlineSmall,
            color = Fr.colors.text,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.code_sent_to, email),
            style = MaterialTheme.typography.bodyMedium,
            color = Fr.colors.text,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(20.dp))

        // Поле кода показывает цифры, ввод — с клавиатуры ниже. Вставить код: кнопка справа или долгое нажатие
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(AuthDimens.FieldHeight)
                .clip(CircleShape)
                .background(Fr.colors.glass)
                .border(1.dp, Fr.colors.glassBorder, CircleShape)
                .pointerInput(Unit) { detectTapGestures(onLongPress = { paste() }) },
            contentAlignment = Alignment.Center
        ) {
            if (code.isEmpty()) {
                Text(stringResource(R.string.hint_code), style = MaterialTheme.typography.bodyLarge, color = Fr.colors.label)
            } else {
                Text(
                    code.chunked(1).joinToString(" "),
                    style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 2.sp),
                    color = Fr.colors.text
                )
            }
            IconButton(onClick = ::paste, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp)) {
                Icon(Icons.Outlined.ContentPaste, stringResource(R.string.paste_code), tint = Fr.colors.text)
            }
        }
        Spacer(Modifier.height(18.dp))
        PrimaryButton(stringResource(R.string.continue_btn), onClick = ::submit, loading = state.loading)

        FormMessage(errorRes = localError ?: state.errorRes, infoRes = state.infoRes)
        TextLink(
            stringResource(R.string.resend_code),
            onClick = {
                code = ""
                if (purpose == CodePurpose.SIGN_UP) vm.resendSignUpCode(email) else vm.resendResetCode(email)
            },
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

// Сам код из текста: сначала отдельное число из 6–8 цифр, иначе все цифры подряд ("123 456")
internal fun codeFromText(text: String): String? {
    val ascii = text.map { if (it.isDigit()) '0' + it.digitToInt() else it }.joinToString("")
    Regex("""(?<!\d)\d{6,$MAX_CODE}(?!\d)""").find(ascii)?.let { return it.value }
    return ascii.filter { it in '0'..'9' }.takeIf { it.length in 6..MAX_CODE }
}

// Цифровая клавиатура: круглые клавиши 3×4, слева внизу «вставить», справа «стереть».
// Порядок цифр одинаков и при персидском языке (там весь интерфейс справа налево)
@Composable
private fun NumericKeyboard(onDigit: (String) -> Unit, onDelete: () -> Unit, onPaste: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val height = LocalConfiguration.current.screenHeightDp
    val size = when {
        height < 680 -> 46.dp
        height < 780 -> 62.dp
        else -> 72.dp
    }
    val gap = when {
        height < 680 -> 6.dp
        height < 780 -> 10.dp
        else -> 14.dp
    }
    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(PASTE, "0", DELETE))
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(gap),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap * 2)) {
                    row.forEach { key ->
                        val isDigit = key.length == 1
                        Box(
                            modifier = Modifier
                                .size(size)
                                .clip(CircleShape)
                                .then(
                                    if (isDigit) Modifier
                                        .background(Fr.colors.chip)
                                        .border(1.dp, Fr.colors.glassBorder, CircleShape)
                                    else Modifier
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    when (key) {
                                        DELETE -> onDelete()
                                        PASTE -> onPaste()
                                        else -> onDigit(key)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            when (key) {
                                DELETE -> Icon(
                                    Icons.AutoMirrored.Outlined.Backspace, stringResource(R.string.delete_digit),
                                    tint = Fr.colors.text, modifier = Modifier.size(26.dp)
                                )
                                PASTE -> Icon(
                                    Icons.Outlined.ContentPaste, stringResource(R.string.paste_code),
                                    tint = Fr.colors.text, modifier = Modifier.size(26.dp)
                                )
                                else -> Text(
                                    key,
                                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.sp, fontWeight = FontWeight.Medium),
                                    color = Fr.colors.text
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val PASTE = "paste"
private const val DELETE = "delete"
