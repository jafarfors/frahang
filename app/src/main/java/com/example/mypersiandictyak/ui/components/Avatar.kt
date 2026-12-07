package com.example.mypersiandictyak.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.SectionLabel
import java.util.Locale

// Нарисованная аватарка вместо фото: в профиле хранится только короткий код, картинку рисует телефон.
// Код: a1:фон:лицо:причёска:волосы:деталь:одежда (номера в списках ниже)
data class AvatarSpec(val bg: Int = 0, val skin: Int = 0, val hair: Int = 0, val hairColor: Int = 0, val extra: Int = 0, val shirt: Int = 0) {
    fun code() = "a1:$bg:$skin:$hair:$hairColor:$extra:$shirt"

    companion object {
        val BG = listOf(0xFFFDEBC8, 0xFFBDC2FF, 0xFFDED4CF, 0xFFFFCACA, 0xFFC2E6A6, 0xFFE2D1F3, 0xFFB8E4E6, 0xFFF6D6A8).map { Color(it) }
        val SKIN = listOf(0xFFFFB703, 0xFF2B2BF5, 0xFF7D6560, 0xFFFF3D00, 0xFF4F7A33, 0xFFA855CC, 0xFFE0A176, 0xFF8D5524, 0xFF0FA3A3).map { Color(it) }
        val HAIR_COLOR = listOf(0xFF111111, 0xFF5A3A22, 0xFFD9A441, 0xFF9E9E9E, 0xFFF5F5F5, 0xFFB8432F).map { Color(it) }
        const val HAIR_STYLES = 7        // пучок, чуб, кудри, длинные, зачёс, каре, без волос
        const val EXTRAS = 6             // нет, очки, серьги, борода, наушники, бусы

        fun parse(code: String?): AvatarSpec? {
            val p = code?.split(':') ?: return null
            if (p.size != 7 || p[0] != "a1") return null
            val n = p.drop(1).map { it.toIntOrNull() ?: return null }
            return AvatarSpec(
                n[0].mod(BG.size), n[1].mod(SKIN.size), n[2].mod(HAIR_STYLES),
                n[3].mod(HAIR_COLOR.size), n[4].mod(EXTRAS), n[5].mod(SKIN.size)
            )
        }

        // Готовые аватарки, как в примере автора
        val PRESETS = listOf(
            AvatarSpec(0, 0, 0, 0, 2, 0), AvatarSpec(1, 1, 1, 0, 1, 1), AvatarSpec(2, 2, 2, 0, 4, 2),
            AvatarSpec(3, 3, 3, 0, 2, 3), AvatarSpec(4, 4, 4, 0, 3, 4), AvatarSpec(5, 5, 5, 0, 5, 5),
            AvatarSpec(6, 8, 6, 0, 1, 8), AvatarSpec(7, 6, 1, 1, 0, 3), AvatarSpec(1, 7, 2, 0, 3, 7),
            AvatarSpec(0, 6, 3, 2, 5, 5), AvatarSpec(4, 7, 5, 1, 2, 4), AvatarSpec(3, 6, 4, 3, 3, 1),
        )
    }
}

// Аватарка с флагом-значком в углу. code == null: пустой круг с силуэтом
@Composable
fun AvatarView(code: String?, flag: String?, size: Dp, modifier: Modifier = Modifier) {
    val spec = AvatarSpec.parse(code)
    Box(modifier.size(size)) {
        Canvas(Modifier.fillMaxSize().clip(CircleShape)) {
            if (spec != null) drawAvatar(spec)
            else {
                drawCircle(Color(0x33FFFFFF))
                drawAvatar(AvatarSpec(), silhouette = Color(0x55FFFFFF))
            }
        }
        flagEmoji(flag)?.let { f ->
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.36f)
                    .clip(CircleShape)
                    .background(Fr.colors.panel)
                    .border(1.dp, Fr.colors.glassBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(f, fontSize = (size.value * 0.2f).sp)
            }
        }
    }
}

private fun DrawScope.drawAvatar(a: AvatarSpec, silhouette: Color? = null) {
    val w = size.width
    fun p(x: Float, y: Float) = Offset(x * w, y * w)
    fun s(x: Float, y: Float) = Size(x * w, y * w)
    val bg = silhouette?.copy(alpha = 0f) ?: AvatarSpec.BG[a.bg]
    val skin = silhouette ?: AvatarSpec.SKIN[a.skin]
    val shirt = silhouette ?: AvatarSpec.SKIN[a.shirt]
    val hair = silhouette ?: AvatarSpec.HAIR_COLOR[a.hairColor]
    val line = if (silhouette != null) Color.Transparent else Color(0xFF111111)
    val white = if (silhouette != null) Color.Transparent else Color.White
    val thin = Stroke(width = w * 0.018f, cap = StrokeCap.Round)

    drawCircle(bg)
    clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(0f, 0f, w, w)) }) {
        // Длинные волосы и каре лежат за лицом и плечами
        if (a.hair == 3) drawRoundRect(hair, p(0.30f, 0.26f), s(0.42f, 0.56f), androidx.compose.ui.geometry.CornerRadius(w * 0.14f))
        if (a.hair == 5) drawRoundRect(hair, p(0.27f, 0.2f), s(0.48f, 0.46f), androidx.compose.ui.geometry.CornerRadius(w * 0.2f))
        // Плечи и шея
        drawOval(shirt, p(0.1f, 0.76f), s(0.8f, 0.6f))
        drawRect(skin, p(0.42f, 0.56f), s(0.16f, 0.26f))
        drawArc(line, 20f, 140f, false, p(0.38f, 0.66f), s(0.24f, 0.16f), style = thin)
        // Лицо и ухо
        drawOval(skin, p(0.34f, 0.22f), s(0.32f, 0.42f))
        drawCircle(skin, w * 0.045f, p(0.66f, 0.44f))
        // Причёска
        when (a.hair) {
            0 -> { drawArc(hair, 180f, 180f, true, p(0.32f, 0.18f), s(0.37f, 0.34f)); drawCircle(hair, w * 0.09f, p(0.7f, 0.33f)) }
            1 -> {
                drawArc(hair, 180f, 180f, true, p(0.32f, 0.17f), s(0.37f, 0.36f))
                drawPath(Path().apply { moveTo(0.36f * w, 0.24f * w); lineTo(0.42f * w, 0.1f * w); lineTo(0.47f * w, 0.2f * w); lineTo(0.53f * w, 0.09f * w); lineTo(0.6f * w, 0.22f * w); close() }, hair)
            }
            2 -> {
                drawArc(hair, 180f, 180f, true, p(0.32f, 0.19f), s(0.37f, 0.32f))
                listOf(0.33f to 0.27f, 0.38f to 0.2f, 0.45f to 0.16f, 0.53f to 0.16f, 0.6f to 0.2f, 0.66f to 0.27f, 0.69f to 0.35f, 0.31f to 0.35f)
                    .forEach { (x, y) -> drawCircle(hair, w * 0.055f, p(x, y)) }
            }
            3 -> drawArc(hair, 180f, 180f, true, p(0.32f, 0.19f), s(0.37f, 0.34f))
            4 -> {
                drawArc(hair, 180f, 180f, true, p(0.32f, 0.18f), s(0.37f, 0.34f))
                drawOval(hair, p(0.3f, 0.15f), s(0.3f, 0.16f))
            }
            5 -> { drawArc(hair, 180f, 180f, true, p(0.31f, 0.18f), s(0.39f, 0.3f)); drawRect(hair, p(0.31f, 0.27f), s(0.08f, 0.28f)) }
            else -> {}
        }
        // Деталь
        when (a.extra) {
            1 -> {
                drawCircle(white, w * 0.055f, p(0.43f, 0.42f), style = thin)
                drawCircle(white, w * 0.055f, p(0.57f, 0.42f), style = thin)
                drawLine(white, p(0.485f, 0.42f), p(0.515f, 0.42f), w * 0.018f)
                drawLine(white, p(0.625f, 0.41f), p(0.66f, 0.4f), w * 0.018f)
            }
            2 -> drawPath(Path().apply {
                moveTo(0.665f * w, 0.49f * w); lineTo(0.69f * w, 0.54f * w); lineTo(0.665f * w, 0.6f * w); lineTo(0.64f * w, 0.54f * w); close()
            }, white, style = thin)
            3 -> drawArc(hair, 0f, 180f, true, p(0.34f, 0.36f), s(0.32f, 0.3f))
            4 -> {
                drawLine(white, p(0.665f, 0.47f), p(0.66f, 0.7f), w * 0.016f)
                drawLine(white, p(0.66f, 0.7f), p(0.6f, 0.86f), w * 0.016f)
            }
            5 -> for (i in 0..8) {
                val t = i / 8f
                drawCircle(white, w * 0.012f, p(0.38f + 0.24f * t, 0.78f + 0.05f * (1 - (2 * t - 1) * (2 * t - 1))))
            }
        }
    }
}

// Флаг страны: код ISO (TJ) → эмодзи 🇹🇯
fun flagEmoji(code: String?): String? {
    val c = code?.uppercase()?.takeIf { it.length == 2 && it.all { ch -> ch in 'A'..'Z' } } ?: return null
    return String(Character.toChars(0x1F1E6 + (c[0] - 'A'))) + String(Character.toChars(0x1F1E6 + (c[1] - 'A')))
}

fun countryName(code: String?): String? = code?.let { Locale("", it).getDisplayCountry(Locale.getDefault()).ifBlank { it } }

// Выбор аватарки: готовые и свой вариант из частей
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AvatarPickerDialog(current: String?, flag: String?, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val colors = Fr.colors
    var spec by remember { mutableStateOf(AvatarSpec.parse(current) ?: AvatarSpec.PRESETS[0]) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.ground)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onDismiss) { Text(stringResource(R.string.cancel), color = colors.text) }
                Spacer(Modifier.weight(1f))
                Text(stringResource(R.string.avatar_title), style = MaterialTheme.typography.titleMedium, color = colors.text)
                Spacer(Modifier.weight(1f))
                TextButton({ onSave(spec.code()) }) { Text(stringResource(R.string.save), color = colors.accent, fontWeight = FontWeight.SemiBold) }
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AvatarView(spec.code(), flag, 132.dp, Modifier.align(Alignment.CenterHorizontally))
                SectionLabel(stringResource(R.string.avatar_ready))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AvatarSpec.PRESETS.forEach { p -> Pick(p == spec, { spec = p }) { AvatarView(p.code(), null, 58.dp) } }
                }
                SectionLabel(stringResource(R.string.avatar_own))
                PartRow(stringResource(R.string.avatar_hair)) {
                    (0 until AvatarSpec.HAIR_STYLES).forEach { i -> Pick(spec.hair == i, { spec = spec.copy(hair = i) }) { AvatarView(spec.copy(hair = i).code(), null, 48.dp) } }
                }
                PartRow(stringResource(R.string.avatar_extra)) {
                    (0 until AvatarSpec.EXTRAS).forEach { i -> Pick(spec.extra == i, { spec = spec.copy(extra = i) }) { AvatarView(spec.copy(extra = i).code(), null, 48.dp) } }
                }
                PartRow(stringResource(R.string.avatar_face)) {
                    AvatarSpec.SKIN.forEachIndexed { i, c -> Swatch(c, spec.skin == i) { spec = spec.copy(skin = i) } }
                }
                PartRow(stringResource(R.string.avatar_hair_color)) {
                    AvatarSpec.HAIR_COLOR.forEachIndexed { i, c -> Swatch(c, spec.hairColor == i) { spec = spec.copy(hairColor = i) } }
                }
                PartRow(stringResource(R.string.avatar_shirt)) {
                    AvatarSpec.SKIN.forEachIndexed { i, c -> Swatch(c, spec.shirt == i) { spec = spec.copy(shirt = i) } }
                }
                PartRow(stringResource(R.string.avatar_background)) {
                    AvatarSpec.BG.forEachIndexed { i, c -> Swatch(c, spec.bg == i) { spec = spec.copy(bg = i) } }
                }
            }
        }
    }
}

@Composable
private fun PartRow(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = Fr.colors.label)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun Pick(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .border(3.dp, if (selected) Fr.colors.accent else Color.Transparent, CircleShape)
            .clickable(onClick = onClick)
            .padding(4.dp)
    ) { content() }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .border(3.dp, if (selected) Fr.colors.accent else Fr.colors.chipBorder, CircleShape)
            .padding(5.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(onClick = onClick)
    )
}

// Выбор страны (для страны в профиле и для флага-значка). Поиск по названию на языке телефона
@Composable
fun CountryPickerDialog(title: String, current: String?, onDismiss: () -> Unit, onSelect: (String?) -> Unit) {
    val colors = Fr.colors
    var query by remember { mutableStateOf("") }
    val all = remember {
        Locale.getISOCountries().map { it to (countryName(it) ?: it) }.sortedBy { it.second }
    }
    val shown = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) all else all.filter { (code, name) -> name.lowercase().contains(q) || code.lowercase() == q }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(colors.ground).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onDismiss) { Text(stringResource(R.string.cancel), color = colors.text) }
                Spacer(Modifier.weight(1f))
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.text)
                Spacer(Modifier.weight(1f))
                TextButton({ onSelect(null) }) { Text(stringResource(R.string.country_none), color = colors.text) }
            }
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
                cursorBrush = SolidColor(colors.text),
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.glass)
                    .border(1.dp, colors.glassBorder, RoundedCornerShape(22.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                decorationBox = { inner ->
                    if (query.isEmpty()) Text(stringResource(R.string.country_search), color = colors.label)
                    inner()
                }
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.first }) { (code, name) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (code == current) colors.chip else Color.Transparent)
                            .clickable { onSelect(code) }
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(flagEmoji(code).orEmpty(), fontSize = 22.sp)
                        Spacer(Modifier.size(12.dp))
                        Text(name, style = MaterialTheme.typography.bodyLarge, color = colors.text)
                    }
                }
            }
        }
    }
}
