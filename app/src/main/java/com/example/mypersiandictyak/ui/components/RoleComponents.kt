package com.example.mypersiandictyak.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.RoleError
import com.example.mypersiandictyak.data.SpellCheck
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.Vazirmatn

private val FieldShape = RoundedCornerShape(18.dp)

// Экран формы: шапка, прокрутка, отступ под нижним меню
@Composable
fun FormScreen(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        AppHeader(onBack = onBack, title = title)
        Column(
            Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DictDimens.Side)
                .padding(bottom = DictDimens.ContentBottomInset),
            verticalArrangement = Arrangement.spacedBy(11.dp),
            content = content
        )
    }
}

@Composable
fun FormSubtitle(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Fr.colors.muted)
}

// Вариант ответа во всю ширину: выбранный светлый, остальные стеклянные
@Composable
fun OptionButton(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = Fr.colors
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(FieldShape)
            .background(if (selected) colors.selected else colors.glass)
            .border(1.dp, if (selected) colors.selected else colors.glassBorder, FieldShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp), color = if (selected) colors.onSelected else colors.text)
    }
}

// Поле с подписью сверху. rtl: арабица справа налево
@Composable
fun LabeledField(
    label: String,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    rtl: Boolean = false,
    isError: Boolean = false,
    enabled: Boolean = true,
    capitalize: Boolean = false,
) {
    val colors = Fr.colors
    val base = MaterialTheme.typography.bodyLarge
    val style = if (rtl) base.copy(fontFamily = Vazirmatn, fontSize = 18.sp, textDirection = TextDirection.Rtl, textAlign = TextAlign.Right, color = colors.text)
    else base.copy(color = colors.text)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.label)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else 3,
            textStyle = style,
            cursorBrush = SolidColor(colors.text),
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                capitalization = if (capitalize) KeyboardCapitalization.Sentences else KeyboardCapitalization.None
            ),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .clip(FieldShape)
                        .background(colors.glass)
                        .border(1.dp, if (isError) MaterialTheme.colorScheme.error else colors.glassBorder, FieldShape)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = if (rtl) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    if (value.text.isEmpty() && placeholder.isNotEmpty()) {
                        // Подсказка внутри поля: мельче и бледнее текста, у арабицы справа
                        Text(placeholder, style = style.copy(color = colors.label.copy(alpha = 0.7f), fontSize = 15.sp), modifier = Modifier.fillMaxWidth())
                    }
                    inner()
                }
            }
        )
    }
}

// Буквы алфавита: вставляются туда, где стоит курсор
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlphabetRow(value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit) = LetterRow(SpellCheck.ALPHABET_KEYS, value, onValueChange)

// Таджикские буквы, которых нет на русской клавиатуре
@Composable
fun TajikRow(value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, capitals: Boolean = false) =
    LetterRow(if (capitals) SpellCheck.TAJIK_KEYS + SpellCheck.TAJIK_KEYS.map { it.uppercase() } else SpellCheck.TAJIK_KEYS, value, onValueChange)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LetterRow(keys: List<String>, value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit) {
    val colors = Fr.colors
    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        keys.forEach { key ->
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.chip)
                    .border(1.dp, colors.chipBorder, RoundedCornerShape(10.dp))
                    .clickable {
                        val s = value.selection
                        val text = value.text.replaceRange(s.min, s.max, key)
                        onValueChange(TextFieldValue(text, TextRange(s.min + key.length)))
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(key, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = colors.text)
            }
        }
    }
}

// Находки правописания под полем: ошибка красным, подсказка жёлтым, кнопка «Исправить»
@Composable
fun SpellIssues(issues: List<SpellCheck.Issue>, onFix: (String) -> Unit) {
    if (issues.isEmpty()) return
    val colors = Fr.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        issues.forEach { issue ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    spellText(issue),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = if (issue.error) MaterialTheme.colorScheme.error else colors.onForeign,
                    modifier = Modifier.weight(1f)
                )
                if (issue.fix != null) {
                    Text(
                        stringResource(R.string.spell_fix),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.text,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.chip)
                            .clickable { onFix(issue.fix) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun spellText(issue: SpellCheck.Issue): String = when (issue.kind) {
    SpellCheck.Kind.UPPERCASE -> stringResource(R.string.spell_uppercase)
    SpellCheck.Kind.LOOKALIKE -> stringResource(R.string.spell_lookalike, issue.detail)
    SpellCheck.Kind.QUOTE -> stringResource(R.string.spell_quote)
    SpellCheck.Kind.DIGRAPH -> stringResource(R.string.spell_digraph, issue.detail)
    SpellCheck.Kind.NOT_ALPHABET -> stringResource(R.string.spell_not_alphabet, issue.detail)
    SpellCheck.Kind.LATIN_IN_FA -> stringResource(R.string.spell_latin_in_fa)
    SpellCheck.Kind.NOT_ARABIC -> stringResource(R.string.spell_not_arabic)
    SpellCheck.Kind.NOT_CYRILLIC -> stringResource(R.string.spell_not_cyrillic)
    SpellCheck.Kind.ARABIC_IN_TRANSLATION -> stringResource(R.string.spell_arabic_in_translation)
    SpellCheck.Kind.SEVERAL -> stringResource(R.string.spell_several)
}

// Отправлять может только суперадмин: объяснение и кнопка заявки
@Composable
fun SuperadminOnly(onRequest: () -> Unit) {
    WarnCard(stringResource(R.string.superadmin_only))
    PrimaryButton(stringResource(R.string.request_title), onRequest)
}

// Жёлтая плашка-предупреждение (дубликат, лимит)
@Composable
fun WarnCard(text: String, modifier: Modifier = Modifier) {
    val colors = Fr.colors
    val shape = RoundedCornerShape(18.dp)
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 19.sp),
        color = colors.onForeign,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.foreign)
            .border(1.dp, colors.accent.copy(alpha = 0.55f), shape)
            .padding(horizontal = 14.dp, vertical = 11.dp)
    )
}

@Composable
fun FormNote(text: String, color: Color = Fr.colors.label) {
    Text(text, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = color, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

fun TextFieldValue.Companion.of(text: String?) = TextFieldValue(text.orEmpty(), TextRange(text.orEmpty().length))

// Ответ сервера простыми словами
@Composable
fun roleErrorText(error: RoleError, column: String? = null): String = when (error) {
    RoleError.LIMIT -> stringResource(R.string.role_err_limit)
    RoleError.COMMENT_REQUIRED -> stringResource(R.string.role_err_comment)
    RoleError.ALREADY_SENT -> stringResource(R.string.role_err_already)
    RoleError.DUPLICATE -> stringResource(R.string.role_err_duplicate)
    RoleError.SPELLING -> stringResource(R.string.role_err_spelling, column.orEmpty())
    RoleError.TOO_LONG -> stringResource(R.string.role_err_too_long)
    RoleError.MISSING_FIELDS -> stringResource(R.string.role_err_missing)
    RoleError.NO_CHANGE -> stringResource(R.string.role_err_no_change)
    RoleError.FORBIDDEN -> stringResource(R.string.role_err_forbidden)
    RoleError.SEATS_FULL -> stringResource(R.string.role_err_seats)
    RoleError.BAD_ROLE, RoleError.BAD_REQUEST -> stringResource(R.string.role_err_bad_request)
    RoleError.NO_WORD -> stringResource(R.string.role_err_no_word)
    RoleError.TOO_SHORT -> stringResource(R.string.role_err_too_short)
    RoleError.NOT_SIGNED_IN -> stringResource(R.string.login_required_text)
    RoleError.NETWORK -> stringResource(R.string.error_network)
    RoleError.NOT_READY -> stringResource(R.string.role_err_not_ready)
}
