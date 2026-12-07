package com.example.mypersiandictyak.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max

// Цвета темы «Ночная бирюза»: тёмный и светлый варианты
@Immutable
data class FrahangColors(
    val isDark: Boolean,
    val ground: Color,
    val text: Color,
    val muted: Color,
    val label: Color,
    val glass: Color,
    val glassBorder: Color,
    val panel: Color,          // меню, когда размытие выключено
    val selected: Color,       // включённая кнопка
    val onSelected: Color,
    val chip: Color,
    val chipBorder: Color,
    val foreign: Color,        // иноязычные синонимы
    val onForeign: Color,
    val accent: Color,
    val aura1: Color,
    val aura2: Color,
    val aura3: Color,
)

val NightColors = FrahangColors(
    isDark = true,
    ground = Color(0xFF06242E),
    text = Color(0xFFEAF6F6),
    muted = Color(0xFFBBD8D9),
    label = Color(0xFF9CC8C9),
    glass = Color(0x17FFFFFF),
    glassBorder = Color(0x2BFFFFFF),
    panel = Color(0xF20A3440),
    selected = Color(0xFFEAF6F6),
    onSelected = Color(0xFF06242E),
    chip = Color(0x12FFFFFF),
    chipBorder = Color(0x38FFFFFF),
    foreign = Color(0x38E3A23A),
    onForeign = Color(0xFFF8D79E),
    accent = Color(0xFFE3A23A),
    aura1 = Color(0xFF0FA3A3),
    aura2 = Color(0xFFB9812A),
    aura3 = Color(0xFF1B5FA8),
)

val DayColors = FrahangColors(
    isDark = false,
    ground = Color(0xFFE9F1F3),
    text = Color(0xFF06303A),
    muted = Color(0xFF365660),
    label = Color(0xFF466670),
    glass = Color(0xA3FFFFFF),
    glassBorder = Color(0xF2FFFFFF),
    panel = Color(0xF7FFFFFF),
    selected = Color(0xFF0B5563),
    onSelected = Color(0xFFFFFFFF),
    chip = Color(0x8CFFFFFF),
    chipBorder = Color(0x3306303A),
    foreign = Color(0xFFF7E6C9),
    onForeign = Color(0xFF6B4708),
    accent = Color(0xFF8A5A0B),
    aura1 = Color(0xFF7FD6D6),
    aura2 = Color(0xFFF2C48A),
    aura3 = Color(0xFF9CC4F2),
)

val LocalFrahangColors = staticCompositionLocalOf { NightColors }

object Fr {
    val colors: FrahangColors
        @Composable @ReadOnlyComposable get() = LocalFrahangColors.current
}

// Мягкие пятна на фоне. Радиальный градиент вместо размытия: выглядит так же на всех версиях Android и не нагружает телефон
fun Modifier.aurora(colors: FrahangColors): Modifier = background(colors.ground).drawBehind {
    val alpha = if (colors.isDark) 0.62f else 0.8f
    fun spot(color: Color, x: Float, y: Float, radius: Float) {
        val center = Offset(size.width * x, size.height * y)
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center, radius), radius, center)
    }
    val base = max(size.width, size.height * 0.6f)
    spot(colors.aura1, 0.05f, 0.05f, base * 0.72f)
    spot(colors.aura2, 1.0f, 0.42f, base * 0.58f)
    spot(colors.aura3, 0.05f, 1.0f, base * 0.78f)
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    corner: Dp = 24.dp,
    onClick: (() -> Unit)? = null,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Fr.colors
    val shape = RoundedCornerShape(corner)
    Column(
        modifier
            .clip(shape)
            .background(colors.glass)
            .border(1.dp, colors.glassBorder, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content
    )
}

// Кнопка-переключатель: Lat, فا, EN, Светлая…
@Composable
fun GlassChip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.labelLarge,
    onClick: () -> Unit,
) {
    val colors = Fr.colors
    val shape = RoundedCornerShape(19.dp)
    Box(
        modifier
            .defaultMinSize(minWidth = 46.dp, minHeight = 38.dp)
            .clip(shape)
            .background(if (selected) colors.selected else colors.chip)
            .border(1.dp, if (selected) colors.selected else colors.chipBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = textStyle, color = if (selected) colors.onSelected else colors.muted, maxLines = 1)
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.trimEnd(':').uppercase(),
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp),
        color = Fr.colors.label
    )
}
