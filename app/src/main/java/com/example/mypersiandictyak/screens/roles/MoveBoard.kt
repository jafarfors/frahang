package com.example.mypersiandictyak.screens.roles

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.ui.components.FormNote
import com.example.mypersiandictyak.ui.components.of
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.SectionLabel
import com.example.mypersiandictyak.ui.theme.Vazirmatn
import kotlin.math.roundToInt

// ── Иранские и неиранские слова ─────────────────────────────────────────────
// Слева основное слово и иранские синонимы, справа неиранские. Первое слово слева — основное.
// Слово перетаскивается пальцем (долгое нажатие и тянуть): соседние слова расступаются, можно менять порядок
// внутри столбца и переносить в другой. Кнопки: ★ сделать основным, стрелка — в другой столбец.
// Латиница, арабица и кириллица переезжают вместе.
internal data class Item(val la: String, val fa: String, val tg: String)

private enum class Side { LEFT, RIGHT }

// Что тянем: откуда, где палец взял слово, размер слова
private data class Drag(val item: Item, val side: Side, val index: Int, val grab: Offset, val width: Float, val height: Float)

private val GAP = 6.dp

@Composable
internal fun MoveBoard(values: MutableMap<String, TextFieldValue>, onMoved: () -> Unit) {
    val colors = Fr.colors
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current

    fun list(col: String) = items(col, values[col]?.text.orEmpty())
    fun pairs(g: String): List<Item> {
        val a = list("${g}_la"); val b = list("${g}_fa"); val c = list("${g}_tg")
        return (0 until maxOf(a.size, b.size)).map { Item(a.getOrNull(it).orEmpty(), b.getOrNull(it).orEmpty(), c.getOrNull(it).orEmpty()) }
    }
    fun setPairs(g: String, items: List<Item>) {
        values["${g}_la"] = TextFieldValue.of(joined("${g}_la", items.map { it.la }.filter { it.isNotEmpty() }))
        values["${g}_fa"] = TextFieldValue.of(joined("${g}_fa", items.map { it.fa }.filter { it.isNotEmpty() }))
        values["${g}_tg"] = TextFieldValue.of(joined("${g}_tg", items.map { it.tg }.filter { it.isNotEmpty() }))
    }

    // Списки читаются заново при каждом действии: жест мог начаться до прошлого переноса
    fun leftNow() = pairs("persian").take(1) + pairs("synonyms_per")
    fun rightNow() = pairs("synonyms_non_persian")
    val hasMain = pairs("persian").isNotEmpty()
    val left = leftNow()
    val right = rightNow()
    if (left.isEmpty() && right.isEmpty()) return

    // Новый порядок: первое слово слева становится основным
    fun write(l: List<Item>, r: List<Item>) {
        setPairs("persian", l.take(1))
        setPairs("synonyms_per", l.drop(1))
        setPairs("synonyms_non_persian", r)
        onMoved()
    }
    fun move(from: Side, index: Int, to: Side, at: Int) {
        val l0 = leftNow(); val r0 = rightNow()
        val l = l0.toMutableList(); val r = r0.toMutableList()
        val src = if (from == Side.LEFT) l else r
        if (index !in src.indices) return
        val item = src.removeAt(index)
        val dst = if (to == Side.LEFT) l else r
        dst.add(at.coerceIn(0, dst.size), item)
        if (l != l0 || r != r0) write(l, r)
    }

    var drag by remember { mutableStateOf<Drag?>(null) }
    var pointer by remember { mutableStateOf(Offset.Zero) }           // палец, в координатах экрана
    var target by remember { mutableStateOf<Pair<Side, Int>?>(null) }  // куда встанет слово (номер среди остальных)
    var board by remember { mutableStateOf(Rect.Zero) }
    val columns = remember { HashMap<Side, Rect>() }
    val bounds = remember { HashMap<String, Rect>() }                  // место каждого слова на экране

    fun keyOf(side: Side, i: Int, it: Item) = "$side|$i|${it.la}|${it.fa}"

    // Куда встанет слово: столбец под пальцем, место — по середине перетаскиваемого слова
    fun findTarget(d: Drag): Pair<Side, Int> {
        val rightCol = columns[Side.RIGHT]
        val side = if (rightCol != null && pointer.x >= rightCol.left) Side.RIGHT else Side.LEFT
        val list = if (side == Side.LEFT) leftNow() else rightNow()
        val middle = pointer.y - d.grab.y + d.height / 2
        var n = 0
        list.forEachIndexed { i, it ->
            if (side == d.side && i == d.index) return@forEachIndexed
            val r = bounds[keyOf(side, i, it)] ?: return@forEachIndexed
            if (r.center.y < middle) n++
        }
        return side to n
    }

    @Composable
    fun Gap(show: Boolean, d: Drag?) {
        val h by animateDpAsState(if (show && d != null) with(density) { d.height.toDp() } + GAP else 0.dp, spring(stiffness = 600f), label = "gap")
        Spacer(Modifier.height(h))
    }

    @Composable
    fun ColumnOf(side: Side, list: List<Item>, modifier: Modifier) {
        val d = drag
        Column(
            modifier
                .clip(RoundedCornerShape(18.dp))
                .background(if (side == Side.LEFT) colors.glass else colors.foreign.copy(alpha = 0.35f))
                .border(1.dp, if (d != null && target?.first == side) colors.accent else colors.glassBorder, RoundedCornerShape(18.dp))
                .onGloballyPositioned { columns[side] = it.boundsInRoot() }
                .heightIn(min = 96.dp)
                .padding(8.dp)
        ) {
            Text(
                stringResource(if (side == Side.LEFT) R.string.move_persian else R.string.move_foreign),
                style = MaterialTheme.typography.labelMedium, color = colors.label,
                modifier = Modifier.padding(bottom = GAP)
            )
            var shown = 0
            list.forEachIndexed { i, item ->
                val k = keyOf(side, i, item)
                key(k) {
                    val dragged = d != null && d.side == side && d.index == i
                    if (!dragged) {
                        Gap(target == side to shown, d)
                        shown++
                    }
                    val isMain = side == Side.LEFT && i == 0 && hasMain
                    Box(
                        Modifier
                            .fillMaxWidth()
                            // Перетаскиваемое слово остаётся на месте невидимым и без высоты: так жест не прерывается
                            .layout { m, c ->
                                val p = m.measure(c)
                                layout(p.width, if (dragged) 0 else p.height) { p.placeRelative(0, 0) }
                            }
                            .alpha(if (dragged) 0f else 1f)
                            .onGloballyPositioned { if (!dragged) bounds[k] = it.boundsInRoot() }
                            .pointerInput(k) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { at ->
                                        val r = bounds[k] ?: return@detectDragGesturesAfterLongPress
                                        pointer = r.topLeft + at
                                        val nd = Drag(item, side, i, at, r.width, r.height)
                                        drag = nd
                                        target = side to i
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        pointer += amount
                                        drag?.let { cur ->
                                            val t = findTarget(cur)
                                            if (t != target) { target = t; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                        }
                                    },
                                    onDragEnd = {
                                        val cur = drag; val t = target
                                        drag = null; target = null
                                        if (cur != null && t != null) move(cur.side, cur.index, t.first, t.second)
                                    },
                                    onDragCancel = { drag = null; target = null }
                                )
                            }
                            .padding(bottom = GAP)
                    ) {
                        Chip(
                            item, isMain, foreign = side == Side.RIGHT,
                            onMakeMain = if (side == Side.LEFT && !isMain) ({ move(Side.LEFT, i, Side.LEFT, 0) }) else null,
                            arrow = if (side == Side.LEFT) "→" else "←",
                            onArrow = { if (side == Side.LEFT) move(Side.LEFT, i, Side.RIGHT, Int.MAX_VALUE) else move(Side.RIGHT, i, Side.LEFT, Int.MAX_VALUE) }
                        )
                    }
                }
            }
            key("$side|end") { Gap(target == side to shown, d) }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionLabel(stringResource(R.string.move_title))
        FormNote(stringResource(R.string.move_hint))
        Box(Modifier.fillMaxWidth().onGloballyPositioned { board = it.boundsInRoot() }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                ColumnOf(Side.LEFT, left, Modifier.weight(1f))
                ColumnOf(Side.RIGHT, right, Modifier.weight(1f))
            }
            // Слово под пальцем рисуется поверх обоих столбцов, ничем не обрезается
            drag?.let { d ->
                val topLeft = pointer - d.grab - board.topLeft
                Box(
                    Modifier
                        .zIndex(10f)
                        .offset { IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()) }
                        .width(with(density) { d.width.toDp() })
                        .shadow(12.dp, RoundedCornerShape(14.dp))
                ) {
                    Chip(d.item, isMain = false, foreign = target?.first == Side.RIGHT, onMakeMain = null, arrow = "", onArrow = {})
                }
            }
        }
    }
}

@Composable
private fun Chip(item: Item, isMain: Boolean, foreign: Boolean, onMakeMain: (() -> Unit)?, arrow: String, onArrow: () -> Unit) {
    val colors = Fr.colors
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (foreign) colors.foreign else colors.panel)
            .border(1.dp, if (isMain) colors.accent else colors.chipBorder, shape)
            .padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            if (isMain) Text(stringResource(R.string.move_main), style = MaterialTheme.typography.labelSmall, color = colors.accent)
            Text(
                item.fa.ifEmpty { item.la }, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = Vazirmatn, fontWeight = FontWeight.SemiBold),
                color = if (foreign) colors.onForeign else colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                listOf(item.la, item.tg).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = if (foreign) colors.onForeign else colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        // ★: сделать основным словом
        if (onMakeMain != null) ChipButton("★", stringResource(R.string.move_make_main), onMakeMain)
        if (arrow.isNotEmpty()) ChipButton(arrow, null, onArrow)
    }
}

@Composable
private fun ChipButton(text: String, label: String?, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = Fr.colors.text,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClickLabel = label, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    )
}
