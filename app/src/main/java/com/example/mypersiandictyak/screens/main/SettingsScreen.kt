package com.example.mypersiandictyak.screens.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mypersiandictyak.BuildConfig
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.Features
import com.example.mypersiandictyak.data.AppPreferences
import com.example.mypersiandictyak.data.AppSettings
import com.example.mypersiandictyak.data.Script
import com.example.mypersiandictyak.data.ThemeMode
import com.example.mypersiandictyak.data.Translation
import com.example.mypersiandictyak.data.TranslationLanguage
import com.example.mypersiandictyak.screens.auth.PrivacyPolicyDialog
import com.example.mypersiandictyak.ui.components.AppHeader
import com.example.mypersiandictyak.ui.components.DictDimens
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.GlassCard
import com.example.mypersiandictyak.ui.theme.GlassChip
import com.example.mypersiandictyak.ui.theme.Inter
import com.example.mypersiandictyak.ui.theme.PtSerif
import com.example.mypersiandictyak.ui.theme.SectionLabel
import com.example.mypersiandictyak.ui.theme.Vazirmatn
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    isSignedIn: Boolean,
    email: String?,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
) {
    val colors = Fr.colors
    var showPolicy by remember { mutableStateOf(false) }
    var showSources by remember { mutableStateOf(false) }
    val currentLanguage = AppPreferences.currentLanguage()

    Column(Modifier.fillMaxSize()) {
        AppHeader(title = stringResource(R.string.nav_settings))
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DictDimens.Side)
                .padding(bottom = DictDimens.ContentBottomInset),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Tile(stringResource(R.string.settings_theme)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        ThemeMode.LIGHT to R.string.theme_light,
                        ThemeMode.DARK to R.string.theme_dark,
                        ThemeMode.AUTO to R.string.theme_auto,
                    ).forEach { (mode, label) ->
                        GlassChip(stringResource(label), AppSettings.theme == mode, Modifier.weight(1f)) { AppSettings.updateTheme(mode) }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile(stringResource(R.string.settings_script), Modifier.weight(1f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        GlassChip("Lat", Script.LA in AppSettings.scripts) { AppSettings.toggle(Script.LA) }
                        GlassChip("فا", Script.FA in AppSettings.scripts, textStyle = MaterialTheme.typography.labelLarge.copy(fontFamily = Vazirmatn)) { AppSettings.toggle(Script.FA) }
                        GlassChip("Тҷ", Script.TG in AppSettings.scripts) { AppSettings.toggle(Script.TG) }
                    }
                }
                Tile(stringResource(R.string.settings_translation), Modifier.weight(1f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        GlassChip("EN", Translation.EN in AppSettings.translations) { AppSettings.toggle(Translation.EN) }
                        GlassChip("RU", Translation.RU in AppSettings.translations) { AppSettings.toggle(Translation.RU) }
                        GlassChip("DE", Translation.DE in AppSettings.translations) { AppSettings.toggle(Translation.DE) }
                    }
                }
            }

            Tile(stringResource(R.string.settings_text_size)) {
                // Пока палец на ползунке, меняется только образец: так движение плавное.
                // Весь интерфейс пересчитывается один раз, когда палец отпущен
                var scale by remember { mutableFloatStateOf(AppSettings.textScale) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.settings_text_sample),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = PtSerif,
                            fontStyle = FontStyle.Italic,
                            fontSize = 16.sp * (scale / AppSettings.textScale)
                        ),
                        color = colors.text,
                        modifier = Modifier.weight(1f)
                    )
                    Text("${(scale * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge, color = colors.accent)
                }
                val sliderColors = SliderDefaults.colors(
                    thumbColor = colors.accent,
                    activeTrackColor = colors.accent,
                    inactiveTrackColor = colors.chipBorder,
                )
                Slider(
                    value = scale,
                    onValueChange = { scale = it },
                    onValueChangeFinished = { AppSettings.updateTextScale(scale) },
                    valueRange = 0.85f..1.3f,
                    colors = sliderColors,
                    thumb = {
                        Box(Modifier.size(24.dp).clip(CircleShape).background(colors.accent))
                    },
                    track = { state ->
                        SliderDefaults.Track(
                            sliderState = state,
                            modifier = Modifier.height(4.dp),
                            colors = sliderColors,
                            thumbTrackGapSize = 0.dp,
                            trackInsideCornerSize = 0.dp,
                            drawStopIndicator = null,
                        )
                    }
                )
            }

            Tile(stringResource(R.string.settings_example_font)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlassChip(
                        stringResource(R.string.font_serif), AppSettings.serifExamples, Modifier.weight(1f),
                        textStyle = MaterialTheme.typography.labelLarge.copy(fontFamily = PtSerif)
                    ) { AppSettings.updateSerifExamples(true) }
                    GlassChip(
                        stringResource(R.string.font_sans), !AppSettings.serifExamples, Modifier.weight(1f),
                        textStyle = MaterialTheme.typography.labelLarge.copy(fontFamily = Inter)
                    ) { AppSettings.updateSerifExamples(false) }
                }
            }

            GlassCard(Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_blur), style = MaterialTheme.typography.bodyLarge, color = colors.text, modifier = Modifier.weight(1f))
                    Switch(
                        checked = AppSettings.blur,
                        onCheckedChange = AppSettings::updateBlur,
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = colors.selected,
                            checkedThumbColor = colors.onSelected,
                            uncheckedTrackColor = colors.chip,
                            uncheckedThumbColor = colors.muted,
                            uncheckedBorderColor = colors.chipBorder,
                        )
                    )
                }
            }

            Tile(stringResource(R.string.settings_interface)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TranslationLanguage.entries.forEach { lang ->
                        GlassChip(
                            stringResource(when (lang) { TranslationLanguage.RU -> R.string.language_russian; TranslationLanguage.FA -> R.string.language_persian; else -> R.string.language_english }),
                            lang == currentLanguage,
                            Modifier.weight(1f)
                        ) { if (lang != currentLanguage) AppPreferences.setLanguage(lang) }
                    }
                }
            }

            if (Features.accounts) Tile(stringResource(R.string.settings_account)) {
                if (isSignedIn) {
                    if (email != null) Text(email, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                    ActionRow(Icons.AutoMirrored.Rounded.Logout, stringResource(R.string.sign_out), onSignOut)
                } else {
                    ActionRow(Icons.AutoMirrored.Rounded.Login, stringResource(R.string.sign_in_link), onSignIn)
                }
            }

            Tile(stringResource(R.string.settings_about)) {
                ActionRow(Icons.Rounded.PrivacyTip, stringResource(R.string.privacy_policy_title)) { showPolicy = true }
                ActionRow(Icons.AutoMirrored.Rounded.MenuBook, stringResource(R.string.sources_title)) { showSources = true }
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.about_text, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium, color = colors.label)
            }
        }
    }

    if (showPolicy) PrivacyPolicyDialog(onDismiss = { showPolicy = false })
    if (showSources) SourcesDialog(onDismiss = { showSources = false })
}

@Composable
private fun Tile(title: String, modifier: Modifier = Modifier.fillMaxWidth(), content: @Composable () -> Unit) {
    GlassCard(modifier) {
        SectionLabel(title)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun ActionRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    val colors = Fr.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = colors.text, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = colors.text)
    }
}
