package com.example.mypersiandictyak.screens.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.mypersiandictyak.ui.components.AlphabetRow
import com.example.mypersiandictyak.ui.components.TajikRow
import com.example.mypersiandictyak.ui.theme.GlassCard
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.Features
import com.example.mypersiandictyak.data.AppSettings
import com.example.mypersiandictyak.data.Script
import com.example.mypersiandictyak.data.SearchViewModel
import com.example.mypersiandictyak.data.Translation
import com.example.mypersiandictyak.ui.components.AppHeader
import com.example.mypersiandictyak.ui.components.CenteredLoader
import com.example.mypersiandictyak.ui.components.CenteredMessage
import com.example.mypersiandictyak.ui.components.DictDimens
import com.example.mypersiandictyak.ui.components.WordListItem
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.GlassChip
import com.example.mypersiandictyak.ui.theme.Vazirmatn

@Composable
fun SearchScreen(
    vm: SearchViewModel,
    onWordClick: (Long) -> Unit,
    onAddWord: () -> Unit = {},
    onTasks: () -> Unit = {},
    onRating: () -> Unit = {},
    onGuide: () -> Unit = {},
) {
    val state by vm.state.collectAsStateWithLifecycle()
    // Поле хранит и место курсора: буква с кнопки встаёт туда, где он стоит
    var field by remember { mutableStateOf(TextFieldValue(state.query, TextRange(state.query.length))) }
    // Запрос могли поменять снаружи (крестик на карточке слова): тогда поле повторяет его
    LaunchedEffect(state.query) {
        val q = vm.state.value.query
        if (field.text != q) field = TextFieldValue(q, TextRange(q.length))
    }
    var showLetters by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val listState = rememberLazyListState()

    // Подгрузка следующей страницы, когда до конца списка остаётся 5 строк
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, state.results.size) { if (nearEnd) vm.loadMore() }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        AppHeader()
        SearchField(
            value = field,
            onValueChange = { field = it; vm.onQueryChange(it.text) },
            onClear = { vm.clear(); focus.clearFocus() },
            onSearch = { focus.clearFocus() },
            lettersOn = showLetters,
            onToggleLetters = { showLetters = !showLetters }
        )
        if (showLetters) {
            // Буквы, которых нет на обычной клавиатуре: латиница словаря и таджикские
            Column(
                Modifier.padding(horizontal = DictDimens.Side).padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val put: (TextFieldValue) -> Unit = { field = it; vm.onQueryChange(it.text) }
                AlphabetRow(field, put)
                TajikRow(field, put, capitals = true)
            }
        }
        Spacer(Modifier.height(10.dp))
        ScriptAndTranslationChips(Modifier.padding(horizontal = DictDimens.Side))
        Spacer(Modifier.height(4.dp))

        Box(Modifier.weight(1f)) {
            when {
                state.query.trim().length < SearchViewModel.MIN_QUERY -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = DictDimens.Side)
                        .padding(top = 8.dp, bottom = DictDimens.ContentBottomInset),
                    verticalArrangement = Arrangement.spacedBy(DictDimens.ItemGap)
                ) {
                    Text(
                        stringResource(R.string.search_empty_text),
                        style = MaterialTheme.typography.bodyMedium, color = Fr.colors.label,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                    )
                    if (Features.accounts) {
                        HomeCard(Icons.Rounded.TaskAlt, stringResource(R.string.tasks_title), stringResource(R.string.tasks_card_text), onTasks)
                        HomeCard(Icons.Rounded.EmojiEvents, stringResource(R.string.rating_title), stringResource(R.string.rating_card_text), onRating)
                    }
                    HomeCard(Icons.AutoMirrored.Rounded.MenuBook, stringResource(R.string.guide_title), stringResource(R.string.guide_card_text), onGuide)
                }
                state.loading -> CenteredLoader()
                state.error -> CenteredMessage(
                    text = stringResource(R.string.search_failed),
                    actionText = stringResource(R.string.retry),
                    onAction = vm::retry
                )
                state.results.isEmpty() -> CenteredMessage(
                    text = stringResource(R.string.search_nothing_found, state.query.trim())
                )
                else -> LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = 8.dp, bottom = DictDimens.ContentBottomInset),
                    verticalArrangement = Arrangement.spacedBy(DictDimens.ItemGap)
                ) {
                    items(state.results, key = { it.id }) { word ->
                        WordListItem(word) { focus.clearFocus(); onWordClick(word.id) }
                    }
                    if (state.loadingMore) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = Fr.colors.text, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            }
                        }
                    }
                }
            }
        }
    }
        // Круглая кнопка «+»: добавить новое слово. Стоит над нижним меню справа
        if (Features.accounts) Box(
            Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = DictDimens.Side, bottom = DictDimens.BottomBarHeight + DictDimens.BottomBarMargin * 2)
                .size(58.dp)
                .clip(CircleShape)
                .background(Fr.colors.accent)
                .clickable { focus.clearFocus(); onAddWord() },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Add, stringResource(R.string.add_word), tint = Fr.colors.ground, modifier = Modifier.size(30.dp))
        }
    }
}

// Карточка на пустом экране поиска: задания, рейтинг, справка
@Composable
private fun HomeCard(icon: ImageVector, title: String, text: String, onClick: () -> Unit) {
    val colors = Fr.colors
    GlassCard(Modifier.fillMaxWidth(), corner = 22.dp, onClick = onClick, contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = colors.accent, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.text)
                Text(text, style = MaterialTheme.typography.bodySmall, color = colors.muted)
            }
        }
    }
}

// Быстрые кнопки: что показывать в списке и в карточке
@Composable
fun ScriptAndTranslationChips(modifier: Modifier = Modifier) {
    val arabicStyle = MaterialTheme.typography.labelLarge.copy(fontFamily = Vazirmatn)
    Row(
        modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlassChip("Lat", Script.LA in AppSettings.scripts) { AppSettings.toggle(Script.LA) }
        GlassChip("فا", Script.FA in AppSettings.scripts, textStyle = arabicStyle) { AppSettings.toggle(Script.FA) }
        GlassChip("Тҷ", Script.TG in AppSettings.scripts) { AppSettings.toggle(Script.TG) }
        Box(Modifier.width(1.dp).height(20.dp).background(Fr.colors.chipBorder))
        GlassChip("EN", Translation.EN in AppSettings.translations) { AppSettings.toggle(Translation.EN) }
        GlassChip("RU", Translation.RU in AppSettings.translations) { AppSettings.toggle(Translation.RU) }
        GlassChip("DE", Translation.DE in AppSettings.translations) { AppSettings.toggle(Translation.DE) }
    }
}

// Текст выравнивается по языку ввода: персидский справа, латиница и кириллица слева
@Composable
private fun SearchField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onClear: () -> Unit,
    onSearch: () -> Unit,
    lettersOn: Boolean,
    onToggleLetters: () -> Unit,
) {
    val query = value.text
    val colors = Fr.colors
    val shape = RoundedCornerShape(26.dp)
    val style = MaterialTheme.typography.bodyLarge.copy(color = colors.text, textDirection = TextDirection.Content)
    Row(
        Modifier
            .padding(horizontal = DictDimens.Side)
            .fillMaxWidth()
            .height(52.dp)
            .clip(shape)
            .background(colors.glass)
            .border(1.dp, colors.glassBorder, shape)
            .padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, null, tint = colors.muted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = style,
            cursorBrush = SolidColor(colors.text),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(stringResource(R.string.search_hint), style = MaterialTheme.typography.bodyLarge, color = colors.label)
                    }
                    inner()
                }
            }
        )
        // Показать или убрать кнопки с буквами á ğ ӣ ҷ…
        Box(
            Modifier
                .size(width = 44.dp, height = 36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (lettersOn) colors.selected else colors.chip)
                .clickable(onClick = onToggleLetters),
            contentAlignment = Alignment.Center
        ) {
            Text("áӣ", style = MaterialTheme.typography.labelLarge, color = if (lettersOn) colors.onSelected else colors.text)
        }
        if (query.isNotEmpty()) {
            IconButton(onClick = onClear, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Rounded.Close, stringResource(R.string.search_clear), tint = colors.muted, modifier = Modifier.size(20.dp))
            }
        }
    }
}
