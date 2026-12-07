package com.example.mypersiandictyak.screens.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.Features
import com.example.mypersiandictyak.data.AppPreferences
import com.example.mypersiandictyak.data.TranslationLanguage
import com.example.mypersiandictyak.ui.components.DictDimens
import com.example.mypersiandictyak.ui.components.HeaderActions
import com.example.mypersiandictyak.ui.components.PrimaryButton
import com.example.mypersiandictyak.ui.components.SecondaryButton
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.GlassCard
import com.example.mypersiandictyak.ui.theme.GlassChip
import com.example.mypersiandictyak.ui.theme.SectionLabel
import com.example.mypersiandictyak.ui.theme.aurora

@Composable
fun OnboardingScreen(
    onClose: () -> Unit,
    onSignIn: () -> Unit,
    onSignUp: () -> Unit,
) {
    val colors = Fr.colors
    val current = AppPreferences.currentLanguage()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .aurora(colors)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        HeaderActions(onBack = null, onClose = onClose)
        Spacer(Modifier.weight(0.5f))
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.SemiBold),
            color = colors.text,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = listOf(
                stringResource(R.string.helloInPersian),
                stringResource(R.string.helloInEnglish),
                stringResource(R.string.helloInRussian)
            ).joinToString("  ·  "),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.weight(1f))

        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = DictDimens.Side)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionLabel(stringResource(R.string.select_language))
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TranslationLanguage.entries.forEach { lang ->
                        GlassChip(
                            stringResource(when (lang) { TranslationLanguage.RU -> R.string.language_russian; TranslationLanguage.FA -> R.string.language_persian; else -> R.string.language_english }),
                            lang == current,
                            Modifier.weight(1f)
                        ) { if (lang != current) AppPreferences.setLanguage(lang) }
                    }
                }
            }
            // Без аккаунтов (RuStore): сразу в словарь
            if (Features.accounts) {
                PrimaryButton(stringResource(R.string.sign_in), onClick = onSignIn)
                SecondaryButton(stringResource(R.string.sign_up), onClick = onSignUp)
            } else {
                PrimaryButton(stringResource(R.string.continue_btn), onClick = onClose)
            }
        }
    }
}
