package com.example.mypersiandictyak.screens.roles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.DictionaryRepository
import com.example.mypersiandictyak.data.DictionaryWord
import com.example.mypersiandictyak.data.RoleException
import com.example.mypersiandictyak.data.RolesRepository
import com.example.mypersiandictyak.data.SpellCheck
import com.example.mypersiandictyak.data.SupabaseProvider
import com.example.mypersiandictyak.data.Transliterator
import com.example.mypersiandictyak.data.local.LocalDictionary
import com.example.mypersiandictyak.data.proposalFields
import com.example.mypersiandictyak.ui.components.AlphabetRow
import com.example.mypersiandictyak.ui.components.CenteredLoader
import com.example.mypersiandictyak.ui.components.FormNote
import com.example.mypersiandictyak.ui.components.FormScreen
import com.example.mypersiandictyak.ui.components.FormSubtitle
import com.example.mypersiandictyak.ui.components.LabeledField
import com.example.mypersiandictyak.ui.components.PrimaryButton
import com.example.mypersiandictyak.ui.components.SecondaryButton
import com.example.mypersiandictyak.ui.components.SpellIssues
import com.example.mypersiandictyak.ui.components.SuperadminOnly
import com.example.mypersiandictyak.ui.components.TajikRow
import com.example.mypersiandictyak.ui.components.WarnCard
import com.example.mypersiandictyak.ui.components.of
import com.example.mypersiandictyak.ui.components.roleErrorText
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.SectionLabel
import com.example.mypersiandictyak.ui.theme.Vazirmatn
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Поле формы. label: подпись простыми словами, hint: пример внутри пустого поля
private data class Field(val col: String, val label: Int, val hint: Int? = null)

private val MAIN_FIELDS = listOf(
    Field("persian_fa", R.string.field_persian_fa, R.string.hint_persian_fa),
    Field("persian_la", R.string.field_persian_la, R.string.hint_persian_la),
    Field("persian_tg", R.string.field_persian_tg, R.string.hint_persian_tg),
)
private val TRANSLATION_FIELDS = listOf(
    Field("english", R.string.field_english, R.string.hint_english),
    Field("russian", R.string.field_russian, R.string.hint_russian),
    Field("german", R.string.field_german, R.string.hint_german),
)
private val SYNONYM_FIELDS = listOf(
    Field("synonyms_per_fa", R.string.field_synonyms_fa, R.string.hint_synonyms_fa),
    Field("synonyms_per_la", R.string.field_synonyms_la, R.string.hint_synonyms_la),
    Field("synonyms_per_tg", R.string.field_synonyms_tg, R.string.hint_synonyms_tg),
)
private val FOREIGN_FIELDS = listOf(
    Field("synonyms_non_persian_fa", R.string.field_foreign_fa, R.string.hint_foreign_fa),
    Field("synonyms_non_persian_la", R.string.field_foreign_la, R.string.hint_foreign_la),
    Field("synonyms_non_persian_tg", R.string.field_foreign_tg, R.string.hint_foreign_tg),
)
private val OTHER_FIELDS = listOf(
    Field("synonyms_en", R.string.field_synonyms_en, R.string.hint_synonyms_en),
    Field("synonyms_ru", R.string.field_synonyms_ru, R.string.hint_synonyms_ru),
    Field("synonyms_de", R.string.field_synonyms_de, R.string.hint_synonyms_de),
    Field("examples_per_fa", R.string.field_examples_fa, R.string.hint_examples_fa),
    Field("examples_per_la", R.string.field_examples_la, R.string.hint_examples_la),
    Field("examples_per_tg", R.string.field_examples_tg, R.string.hint_examples_tg),
    Field("examples_en", R.string.field_examples_en, R.string.hint_examples_en),
    Field("examples_ru", R.string.field_examples_ru, R.string.hint_examples_ru),
)
private val FIELDS = MAIN_FIELDS + TRANSLATION_FIELDS + SYNONYM_FIELDS + FOREIGN_FIELDS + OTHER_FIELDS
private val TRANSLATIONS = setOf("english", "russian", "german")

// Группы «латиница / арабица / кириллица», в которых работает автозаполнение
private val GROUPS = listOf("persian", "synonyms_per", "synonyms_non_persian")

private fun isArray(col: String) = col.startsWith("synonyms_") || col.startsWith("examples_")

private fun DictionaryWord.value(col: String): Any? = when (col) {
    "persian_la" -> persianLa; "persian_fa" -> persianFa; "persian_tg" -> persianTg
    "english" -> english; "russian" -> russian; "german" -> german
    "synonyms_per_la" -> synonymsPerLa; "synonyms_per_fa" -> synonymsPerFa; "synonyms_per_tg" -> synonymsPerTg
    "synonyms_non_persian_la" -> synonymsNonPersianLa; "synonyms_non_persian_fa" -> synonymsNonPersianFa
    "synonyms_non_persian_tg" -> synonymsNonPersianTg
    "synonyms_en" -> synonymsEn; "synonyms_ru" -> synonymsRu; "synonyms_de" -> synonymsDe
    "examples_per_la" -> examplesPerLa; "examples_per_fa" -> examplesPerFa; "examples_per_tg" -> examplesPerTg
    "examples_en" -> examplesEn; "examples_ru" -> examplesRu
    else -> null
}

@Suppress("UNCHECKED_CAST")
private fun textOf(col: String, v: Any?): String = if (isArray(col)) SpellCheck.join(col, v as List<String>?) else (v as String?).orEmpty()

// Значение поля в том виде, в каком уйдёт на сервер
private fun parsed(col: String, text: String): Any? =
    if (isArray(col)) SpellCheck.split(col, text).ifEmpty { null } else SpellCheck.nfc(text.trim().replace(Regex("\\s+"), " ")).ifEmpty { null }

// Значения поля списком: у основного слова одно, у синонимов через запятую
internal fun items(col: String, text: String): List<String> =
    if (isArray(col)) SpellCheck.split(col, text) else listOfNotNull(SpellCheck.nfc(text.trim()).ifEmpty { null })

internal fun joined(col: String, list: List<String>): String = if (isArray(col)) SpellCheck.join(col, list) else list.firstOrNull().orEmpty()

// Автозаполнение одной группы, как в dict_manager. from: какое поле человек печатал последним ("fa" или "la").
// gen: что программа сама поставила в поле (по номеру значения). Значение, которое человек поправил, больше не меняется
private class Auto {
    var from: String? = null
    val gen = mapOf("la" to HashMap<Int, String>(), "fa" to HashMap(), "tg" to HashMap())
    var kind: Transliterator.Kind? = null
    fun reset() { from = null; gen.values.forEach { it.clear() }; kind = null }
}

// Новое слово (wordId == null) или правка строки. Отправляет только суперадмин, решает владелец
@Composable
fun ProposalScreen(
    wordId: Long?,
    onBack: () -> Unit,
    onOpenWord: (Long) -> Unit,
    onGuide: () -> Unit = {},
    onSignIn: () -> Unit = {},
    onRoleRequest: () -> Unit = {},
) {
    val status by RolesRepository.status.collectAsState()
    val history by RolesRepository.history.collectAsState()
    val signedIn = remember { SupabaseProvider.client.auth.currentUserOrNull() != null }
    var statusLoaded by remember { mutableStateOf(status != null) }
    var word by remember { mutableStateOf<DictionaryWord?>(null) }
    var loaded by remember { mutableStateOf(wordId == null) }
    val values = remember { mutableStateMapOf<String, TextFieldValue>() }
    var comment by remember { mutableStateOf(TextFieldValue("")) }
    var duplicate by remember { mutableStateOf<DictionaryWord?>(null) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<RoleException?>(null) }
    var sent by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    val autos = remember { GROUPS.associateWith { Auto() } }
    var autoTick by remember { mutableIntStateOf(0) }       // перерисовать подпись «откуда написание»
    val loans = remember { mutableStateMapOf<String, List<String>?>() }   // арабица → иранские слова (null: не арабизм)
    val scope = rememberCoroutineScope()

    fun text(col: String) = values[col]?.text.orEmpty()

    LaunchedEffect(wordId) {
        runCatching { RolesRepository.refresh() }
        statusLoaded = true
        if (wordId != null) {
            word = runCatching { DictionaryRepository().getWord(wordId) }.getOrNull()
            word?.let { w -> FIELDS.forEach { values[it.col] = TextFieldValue.of(textOf(it.col, w.value(it.col))) } }
            loaded = true
        }
    }

    val la = text("persian_la")
    val fa = text("persian_fa")

    // Дубликат ищем в словаре на телефоне, сервер проверит ещё раз
    LaunchedEffect(la, fa, loaded) {
        if (!loaded) return@LaunchedEffect
        delay(250)
        val laNew = parsed("persian_la", la) as String?
        val faNew = parsed("persian_fa", fa) as String?
        val w = word
        duplicate = LocalDictionary.findSame(
            laNew?.takeIf { w == null || it != w.persianLa },
            faNew?.takeIf { w == null || it != w.persianFa },
            wordId
        )
    }

    // Автозаполнение: для каждой группы своя пара полей
    GROUPS.forEach { g ->
        val faText = text("${g}_fa")
        val laText = text("${g}_la")
        LaunchedEffect(g, faText, laText, loaded) {
            if (!loaded) return@LaunchedEffect
            delay(500)
            // Арабизмы из списка автора: для предупреждений
            items("${g}_fa", faText).forEach { if (it !in loans) loans[it] = Transliterator.loan(it) }
            val a = autos.getValue(g)
            val from = a.from ?: return@LaunchedEffect
            val to = if (from == "fa") "la" else "fa"
            val srcCol = "${g}_$from"
            val dstCol = "${g}_$to"
            val src = items(srcCol, text(srcCol))
            val dst = items(dstCol, text(dstCol)).toMutableList()
            val gen = a.gen.getValue(to)
            var worst: Transliterator.Kind? = null
            src.forEachIndexed { i, s ->
                if (i > dst.size || SpellCheck.check(srcCol, s).any { it.error }) return@forEachIndexed
                val cur = dst.getOrNull(i)
                if (cur == null || cur == gen[i]) {
                    val ans = if (from == "fa") Transliterator.toLa(s) else Transliterator.toFa(s)
                    if (ans.text.isEmpty()) return@forEachIndexed
                    if (cur == null) dst.add(ans.text) else dst[i] = ans.text
                    gen[i] = ans.text
                    val w = worst
                    if (w == null || ans.kind.ordinal > w.ordinal) worst = ans.kind
                }
            }
            // Значение убрали: программное в поле-сестре тоже уходит
            while (dst.size > src.size && dst.last() == gen[dst.size - 1]) { gen.remove(dst.size - 1); dst.removeAt(dst.size - 1) }
            val next = joined(dstCol, dst)
            if (next != text(dstCol)) values[dstCol] = TextFieldValue.of(next)
            if (worst != null) { a.kind = worst; autoTick++ }

            // Кириллица следует за латиницей, пока её не поправили вручную
            val laItems = items("${g}_la", text("${g}_la"))
            val faItems = items("${g}_fa", text("${g}_fa"))
            val tgCol = "${g}_tg"
            val tg = items(tgCol, text(tgCol)).toMutableList()
            val genTg = a.gen.getValue("tg")
            laItems.forEachIndexed { i, l ->
                if (i > tg.size || SpellCheck.check("${g}_la", l).any { it.error }) return@forEachIndexed
                val cur = tg.getOrNull(i)
                if (cur == null || cur == genTg[i]) {
                    val t = Transliterator.toTajik(l, faItems.getOrNull(i))
                    if (cur == null) tg.add(t) else tg[i] = t
                    genTg[i] = t
                }
            }
            while (tg.size > laItems.size && tg.last() == genTg[tg.size - 1]) { genTg.remove(tg.size - 1); tg.removeAt(tg.size - 1) }
            val nextTg = joined(tgCol, tg)
            if (nextTg != text(tgCol)) values[tgCol] = TextFieldValue.of(nextTg)
        }
    }

    val issues = remember { mutableMapOf<String, List<SpellCheck.Issue>>() }
    val required = stringResource(R.string.field_required)
    val optional = stringResource(R.string.field_optional)
    val oneOf = stringResource(R.string.field_one_translation)

    @Composable
    fun FieldBlock(f: Field) {
        val v = values[f.col] ?: TextFieldValue("")
        val found = if (isArray(f.col)) SpellCheck.split(f.col, v.text).flatMap { SpellCheck.check(f.col, it) }
        else SpellCheck.check(f.col, v.text)
        issues[f.col] = found
        // У нового слова подпись говорит, обязательно ли поле
        val mark = when {
            word != null -> ""
            f.col == "persian_la" || f.col == "persian_fa" -> " · $required"
            f.col in TRANSLATIONS -> " · $oneOf"
            else -> " · $optional"
        }
        LabeledField(
            label = f.col + mark,
            value = v,
            onValueChange = { nv ->
                values[f.col] = nv; error = null
                GROUPS.firstOrNull { f.col == "${it}_la" || f.col == "${it}_fa" }?.let { g -> autos.getValue(g).from = f.col.takeLast(2) }
            },
            placeholder = f.hint?.let { stringResource(it) }.orEmpty(),
            singleLine = !f.col.startsWith("examples"),
            rtl = f.col.endsWith("_fa"),
            isError = found.any { it.error },
        )
        // Исправление для массива: подставляем в то значение, где нашлась ошибка
        SpellIssues(found) { fix ->
            if (isArray(f.col)) {
                val list = SpellCheck.split(f.col, v.text).map { item -> if (SpellCheck.check(f.col, item).any { it.fix == fix }) fix else item }
                values[f.col] = TextFieldValue.of(SpellCheck.join(f.col, list))
            } else values[f.col] = TextFieldValue.of(fix)
        }
        if (f.col.endsWith("_la")) AlphabetRow(v) { values[f.col] = it }
        if (f.col.endsWith("_tg")) TajikRow(v, { values[f.col] = it })

        val g = GROUPS.firstOrNull { f.col.startsWith("${it}_") }
        if (g != null && f.col == "${g}_fa" && found.none { it.error }) {
            // Арабские слова: из списка арабизмов автора или по редким буквам
            items(f.col, v.text).forEach { item ->
                val l = loans[item]
                val letters = Transliterator.arabicLetters(item)
                when {
                    g == "synonyms_non_persian" -> {}
                    l != null -> WarnCard(
                        stringResource(if (g == "persian") R.string.warn_loan else R.string.warn_loan_synonym, item) +
                            if (l.isNotEmpty()) "\n" + stringResource(R.string.warn_loan_words, l.joinToString("، ")) else ""
                    )
                    letters.isNotEmpty() && g == "persian" -> WarnCard(stringResource(R.string.warn_arabic_letters, letters))
                }
            }
        }
        if (g != null && f.col == "${g}_la") {
            val a = autos.getValue(g)
            if (g == "persian" && a.from != null && autoTick >= 0) a.kind?.let { k ->
                FormNote(
                    stringResource(when (k) {
                        Transliterator.Kind.EXACT -> R.string.convert_exact
                        Transliterator.Kind.COMPOSED -> R.string.convert_composed
                        Transliterator.Kind.GUESS -> R.string.convert_guess
                    }),
                    if (k == Transliterator.Kind.EXACT) Fr.colors.label else Fr.colors.accent
                )
            }
            // Согласные латиницы и арабицы в каждой паре
            val laItems = items(f.col, v.text)
            val faItems = items("${g}_fa", text("${g}_fa"))
            if (found.none { it.error } && issues["${g}_fa"].orEmpty().none { it.error }) {
                if (g != "persian" && laItems.isNotEmpty() && faItems.isNotEmpty() && laItems.size != faItems.size) {
                    FormNote(stringResource(R.string.warn_synonyms_count, faItems.size, laItems.size), Fr.colors.accent)
                } else laItems.zip(faItems).filter { (x, y) -> Transliterator.consonantsOk(y, x) == false }.forEach { (x, y) ->
                    WarnCard(stringResource(R.string.warn_consonants, x, y))
                }
            }
        }
    }

    val title = stringResource(if (wordId == null) R.string.propose_new_title else R.string.propose_edit_title)
    FormScreen(title, onBack) {
        if (!signedIn) {
            WarnCard(stringResource(R.string.propose_login))
            PrimaryButton(stringResource(R.string.sign_in), onSignIn)
            GuideLink(onGuide)
            return@FormScreen
        }
        if (!loaded || !statusLoaded) { CenteredLoader(); return@FormScreen }
        if (status?.role?.canPropose != true) { SuperadminOnly(onRoleRequest); return@FormScreen }
        if (sent) {
            WarnCard(stringResource(R.string.propose_sent))
            PrimaryButton(stringResource(R.string.back), onBack)
            return@FormScreen
        }
        // Правка этого слова уже на проверке: вторую не отправить
        val pending = wordId?.let { id -> history.firstOrNull { it.wordId == id && it.pending && (it.kind == "edit" || it.kind == "delete") } }
        if (pending != null) {
            WarnCard(stringResource(R.string.sent_edit_pending))
            PrimaryButton(stringResource(R.string.back), onBack)
            return@FormScreen
        }
        word?.let { FormSubtitle("id ${it.id}") } ?: FormSubtitle(stringResource(R.string.propose_new_text))
        GuideLink(onGuide)

        duplicate?.let { d ->
            WarnCard(
                stringResource(R.string.propose_duplicate) + "\n" +
                    listOfNotNull(d.persianLa, d.persianFa, d.english ?: d.russian).joinToString(" · "),
                Modifier.clickable { onOpenWord(d.id) }
            )
        }
        // Это слово пользователь уже предлагал
        val sentBefore = if (word == null) RolesRepository.newSent(parsed("persian_la", la) as String?, parsed("persian_fa", fa) as String?) else null
        sentBefore?.let { WarnCard(stringResource(R.string.sent_new_before, sentStatus(it).first)) }

        SectionLabel(stringResource(R.string.form_word))
        MAIN_FIELDS.forEach { FieldBlock(it) }
        SectionLabel(stringResource(R.string.form_translations))
        TRANSLATION_FIELDS.forEach { FieldBlock(it) }
        SectionLabel(stringResource(R.string.form_synonyms))
        SYNONYM_FIELDS.forEach { FieldBlock(it) }
        SectionLabel(stringResource(R.string.form_foreign))
        FOREIGN_FIELDS.forEach { FieldBlock(it) }

        MoveBoard(values) { GROUPS.forEach { autos.getValue(it).reset() } }

        SectionLabel(stringResource(R.string.form_more))
        OTHER_FIELDS.forEach { FieldBlock(it) }

        LabeledField(
            stringResource(R.string.propose_comment), comment, { if (it.text.length <= 1000) comment = it },
            placeholder = stringResource(R.string.hint_comment), singleLine = false, capitalize = true
        )

        // Изменённым считается только поле, текст которого поменяли: так значения с запятой внутри не разбиваются сами
        val changed = FIELDS
            .filter { f -> word == null || text(f.col) != textOf(f.col, word!!.value(f.col)) }
            .associate { f -> f.col to parsed(f.col, text(f.col)) }
            .filter { (_, v) -> word != null || v != null }
        // Старые значения, которые не трогали, отправку не блокируют
        val hasErrors = issues.filterKeys { it in changed }.values.any { list -> list.any { it.error } }
        val complete = word != null || (changed["persian_la"] != null && changed["persian_fa"] != null &&
            (changed["english"] ?: changed["russian"] ?: changed["german"]) != null)
        error?.let { WarnCard(roleErrorText(it.error, it.column)) }
        if (word == null && !complete) FormNote(stringResource(R.string.propose_need_fields))
        if (word != null && text("persian_la").isBlank() && text("persian_fa").isBlank()) FormNote(stringResource(R.string.move_main_empty), Fr.colors.accent)
        if (hasErrors) FormNote(stringResource(R.string.propose_fix_errors), Fr.colors.accent)

        PrimaryButton(
            stringResource(R.string.propose_send),
            enabled = changed.isNotEmpty() && !hasErrors && complete && duplicate == null && sentBefore == null && status?.left != 0,
            loading = sending,
            onClick = {
                sending = true; error = null
                scope.launch {
                    try {
                        RolesRepository.submitProposal(if (word == null) "new" else "edit", wordId, proposalFields(changed), comment.text)
                        sent = true
                    } catch (e: RoleException) {
                        error = e
                    } finally {
                        sending = false
                    }
                }
            }
        )
        if (word != null) SecondaryButton(stringResource(R.string.propose_delete), { askDelete = true })
        status?.let { FormNote(stringResource(R.string.role_left_today, it.left, it.limit) + " " + stringResource(R.string.propose_owner_applies)) }
    }

    if (askDelete) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text(stringResource(R.string.propose_delete), color = Fr.colors.text) },
            text = { Text(stringResource(R.string.propose_delete_text), color = Fr.colors.text) },
            confirmButton = {
                TextButton({
                    askDelete = false
                    sending = true; error = null
                    scope.launch {
                        try {
                            RolesRepository.submitProposal("delete", wordId, null, comment.text)
                            sent = true
                        } catch (e: RoleException) {
                            error = e
                        } finally {
                            sending = false
                        }
                    }
                }) { Text(stringResource(R.string.propose_delete_confirm), color = Fr.colors.text) }
            },
            dismissButton = { TextButton({ askDelete = false }) { Text(stringResource(R.string.cancel), color = Fr.colors.text) } }
        )
    }
}

// Ссылка на справку «Как правильно писать»
@Composable
private fun GuideLink(onGuide: () -> Unit) {
    val colors = Fr.colors
    Text(
        stringResource(R.string.guide_link) + "  →",
        style = MaterialTheme.typography.labelLarge,
        color = colors.text,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.chip)
            .clickable(onClick = onGuide)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    )
}
