package com.example.mypersiandictyak.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.example.mypersiandictyak.data.AppSettings
import com.example.mypersiandictyak.data.ThemeMode

// Без динамических цветов Android 12: иначе системные обои перекрашивают кнопки и поля
private val DarkScheme = darkColorScheme(
    primary = NightColors.selected,
    onPrimary = NightColors.onSelected,
    secondary = NightColors.accent,
    background = NightColors.ground,
    onBackground = NightColors.text,
    surface = Color(0xFF0D3A47),
    onSurface = NightColors.text,
    surfaceVariant = Color(0xFF12495A),
    onSurfaceVariant = NightColors.muted,
    surfaceContainerHigh = Color(0xFF0D3A47),
    error = Color(0xFFF2867D),
)

private val LightScheme = lightColorScheme(
    primary = DayColors.selected,
    onPrimary = DayColors.onSelected,
    secondary = DayColors.accent,
    background = DayColors.ground,
    onBackground = DayColors.text,
    surface = Color.White,
    onSurface = DayColors.text,
    surfaceVariant = Color(0xFFDDE9EC),
    onSurfaceVariant = DayColors.muted,
    surfaceContainerHigh = Color.White,
    error = ErrorRed,
)

@Composable
fun isAppInDarkTheme(): Boolean = when (AppSettings.theme) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.AUTO -> isSystemInDarkTheme()
}

@Composable
fun MyPersianDictYakTheme(content: @Composable () -> Unit) {
    val dark = isAppInDarkTheme()
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalFrahangColors provides if (dark) NightColors else DayColors,
        LocalDensity provides Density(density.density, density.fontScale * AppSettings.textScale),
    ) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = if (androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "fa") typographyWith(Vazirmatn) else AppTypography,
            content = content
        )
    }
}
