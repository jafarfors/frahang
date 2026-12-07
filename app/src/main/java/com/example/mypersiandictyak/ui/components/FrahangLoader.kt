package com.example.mypersiandictyak.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.mypersiandictyak.ui.theme.Fr
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Анимация загрузки: мягкая капля из стекла плавно меняет форму, медленно вращается
// и переливается цветами: бирюза → синий → розовый → шафран → бирюза (по примеру автора).
// Рисуется на Canvas, без картинок и библиотек: одинаково на всех версиях Android.
private val PALETTE = listOf(
    Color(0xFF2FE0C2), Color(0xFF3A8DFF), Color(0xFFE0457B), Color(0xFFE3A23A), Color(0xFF2FE0C2),
)

private fun lerpColor(a: Color, b: Color, t: Float) = Color(
    a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f
)

// Цвет по кругу палитры, phase 0..1
private fun paletteAt(phase: Float): Color {
    val x = ((phase % 1f) + 1f) % 1f * (PALETTE.size - 1)
    val i = x.toInt().coerceAtMost(PALETTE.size - 2)
    return lerpColor(PALETTE[i], PALETTE[i + 1], x - i)
}

@Composable
fun FrahangLoader(modifier: Modifier = Modifier, size: Dp = 120.dp, text: String? = null) {
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time = (it - start) / 1_000_000_000f }
    }
    // Появляется не сразу: короткая загрузка не мигает
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(180); shown.animateTo(1f, tween(450)) }

    val color = paletteAt(time / 9f)
    val color2 = paletteAt(time / 9f + 0.25f)
    Column(modifier.alpha(shown.value), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(size * 0.12f)) {
        Canvas(Modifier.size(size * 1.6f)) { drawBlob(time, color, color2) }
        if (text != null) {
            val pulse = 0.55f + 0.45f * ((sin(time * 2.4f) + 1f) / 2f)
            Text(
                text,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = lerpColor(Fr.colors.muted, color, 0.45f).copy(alpha = pulse)
            )
        }
    }
}

private fun DrawScope.drawBlob(t: Float, color: Color, color2: Color) {
    val c = center
    val r = size.minDimension / 3.3f

    // Форма: окружность с несколькими медленными волнами, у каждой своя скорость
    val path = Path()
    val steps = 120
    for (i in 0..steps) {
        val a = (i.toFloat() / steps) * 2f * PI.toFloat()
        val k = 1f +
            0.085f * sin(2f * a + t * 0.9f) +
            0.06f * sin(3f * a - t * 1.3f + 1.1f) +
            0.04f * sin(4f * a + t * 0.7f + 2.3f) +
            0.025f * sin(5f * a - t * 1.7f)
        val p = Offset(c.x + cos(a) * r * k, c.y + sin(a) * r * k)
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    path.close()

    // Мягкое свечение вокруг
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent), c, r * 2.1f), r * 2.1f, c)

    // Лучи, как отблеск на стекле
    rotate(t * 12f, c) {
        for (i in 0 until 4) {
            val a = i * PI.toFloat() / 2f + PI.toFloat() / 4f
            val dir = Offset(cos(a), sin(a))
            drawLine(
                Brush.linearGradient(listOf(Color.Transparent, color2.copy(alpha = 0.35f), Color.Transparent), c - dir * r * 2f, c + dir * r * 2f),
                c - dir * r * 2f, c + dir * r * 2f, strokeWidth = r * 0.025f, blendMode = BlendMode.Plus
            )
        }
    }

    rotate(t * 18f, c) {
        // Тёмное тело капли
        drawPath(path, Brush.radialGradient(listOf(Color(0xFF0A1A20), Color(0xFF02080B)), c + Offset(-r * 0.2f, -r * 0.25f), r * 1.3f))
        // Внутренний отсвет снизу
        drawPath(path, Brush.radialGradient(listOf(color.copy(alpha = 0.45f), Color.Transparent), c + Offset(r * 0.25f, r * 0.55f), r * 0.9f))
        // Светящийся край: несколько обводок от широкой бледной к тонкой яркой
        listOf(0.22f to 0.12f, 0.12f to 0.25f, 0.05f to 0.6f, 0.018f to 1f).forEach { (w, alpha) ->
            drawPath(
                path,
                Brush.sweepGradient(listOf(color.copy(alpha = alpha), color2.copy(alpha = alpha * 0.8f), color.copy(alpha = alpha * 0.4f), color.copy(alpha = alpha)), c),
                style = Stroke(width = r * w)
            )
        }
        // Блик
        drawCircle(Color.White.copy(alpha = 0.55f), r * 0.03f, c + Offset(-r * 0.05f, -r * 0.78f))
    }
}
