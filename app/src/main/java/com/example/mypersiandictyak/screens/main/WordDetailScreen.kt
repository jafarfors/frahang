package com.example.mypersiandictyak.screens.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.Features
import com.example.mypersiandictyak.data.AppSettings
import com.example.mypersiandictyak.data.DictionaryFormatter
import com.example.mypersiandictyak.data.DictionaryWord
import com.example.mypersiandictyak.data.LoadState
import com.example.mypersiandictyak.data.RolesRepository
import com.example.mypersiandictyak.data.SupabaseProvider
import io.github.jan.supabase.auth.auth
import com.example.mypersiandictyak.ui.theme.GlassChip
import com.example.mypersiandictyak.data.Translation
import com.example.mypersiandictyak.data.WordViewModel
import com.example.mypersiandictyak.ui.components.AppHeader
import com.example.mypersiandictyak.ui.components.CenteredLoader
import com.example.mypersiandictyak.ui.components.CenteredMessage
import com.example.mypersiandictyak.ui.components.DictDimens
import com.example.mypersiandictyak.ui.components.WordTitle
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.GlassCard
import com.example.mypersiandictyak.ui.theme.Inter
import com.example.mypersiandictyak.ui.theme.PtSerif
import com.example.mypersiandictyak.data.SentItem
import com.example.mypersiandictyak.screens.roles.sentStatus
import com.example.mypersiandictyak.ui.theme.SectionLabel
import com.example.mypersiandictyak.ui.theme.Vazirmatn

@Composable
fun WordDetailScreen(
    onBack: () -> Unit,
    onClose: () -> Unit,
    onNeedLogin: () -> Unit,
    onReport: (Long) -> Unit = {},
    onPropose: (Long) -> Unit = {},
    onRoleRequest: () -> Unit = {},
    vm: WordViewModel = viewModel(),
) {
    val roleStatus by RolesRepository.status.collectAsStateWithLifecycle()
    val history by RolesRepository.history.collectAsStateWithLifecycle()
    val wordState by vm.word.collectAsStateWithLifecycle()
    val isFavorite by vm.isFavorite.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        AppHeader(onBack = onBack, onClose = onClose)
        when (val s = wordState) {
            LoadState.Loading -> CenteredLoader()
            LoadState.Failed -> CenteredMessage(
                text = stringResource(R.string.search_failed),
                actionText = stringResource(R.string.retry),
                onAction = vm::load
            )
            is LoadState.Ready -> WordContent(
                word = s.data,
                isFavorite = isFavorite,
                onToggleFavorite = { vm.toggleFavorite(onNeedLogin) },
                canPropose = roleStatus?.role?.canPropose == true,
                sent = history.firstOrNull { it.wordId == s.data.id },
                editPending = history.any { it.wordId == s.data.id && it.pending && (it.kind == "edit" || it.kind == "delete") },
                onReport = { onReport(s.data.id) },
                onPropose = {
                    // Гость сначала входит, обычный пользователь подаёт заявку на суперадмина
                    when {
                        SupabaseProvider.client.auth.currentUserOrNull() == null -> onNeedLogin()
                        roleStatus?.role?.canPropose == true -> onPropose(s.data.id)
                        else -> onRoleRequest()
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordContent(
    word: DictionaryWord,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    canPropose: Boolean,
    sent: SentItem?,
    editPending: Boolean,
    onReport: () -> Unit,
    onPropose: () -> Unit,
) {
    val colors = Fr.colors
    val scripts = AppSettings.scripts
    val selected = AppSettings.translations
    val translation = DictionaryFormatter.translations(word, selected).joinToString(" · ")
    val persianSyn = DictionaryFormatter.persianSynonyms(word, scripts)
    val foreignSyn = DictionaryFormatter.foreignSynonyms(word, scripts)
    val examples = DictionaryFormatter.examples(word, scripts, selected)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = DictDimens.Side)
            .padding(bottom = DictDimens.ContentBottomInset),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScriptAndTranslationChips()

        GlassCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.Top) {
                WordTitle(word, big = true, modifier = Modifier.weight(1f))
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = stringResource(if (isFavorite) R.string.remove_favorite else R.string.add_favorite),
                        tint = if (isFavorite) colors.accent else colors.text,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                translation.ifEmpty { stringResource(R.string.no_translation) },
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium, fontSize = 18.sp, lineHeight = 24.sp),
                color = colors.text
            )
        }

        // Синонимы перевода: у каждого языка свой блок, в порядке кнопок EN, RU, DE
        listOf(
            Translation.EN to R.string.synonyms_english,
            Translation.RU to R.string.synonyms_russian,
            Translation.DE to R.string.synonyms_german,
        ).forEach { (language, title) ->
            val items = if (language in selected) DictionaryFormatter.translationSynonyms(word, language) else emptyList()
            if (items.isNotEmpty()) {
                Section(stringResource(title)) {
                    Text(items.joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                }
            }
        }
        if (persianSyn.isNotEmpty()) {
            Section(stringResource(R.string.synonyms)) {
                Tags(persianSyn, colors.chip, colors.text)
            }
        }
        if (foreignSyn.isNotEmpty()) {
            Section(stringResource(R.string.foreign_synonyms)) {
                Tags(foreignSyn, colors.foreign, colors.onForeign)
            }
        }
        if (examples.isNotEmpty()) {
            Section(stringResource(R.string.examples)) {
                examples.forEachIndexed { i, ex ->
                    if (i > 0) Spacer(Modifier.height(14.dp))
                    ExampleBlock(ex)
                }
            }
        }

        // Без аккаунтов (RuStore) отправлять ничего нельзя: кнопок нет
        if (!Features.accounts) return@Column
        // Что пользователь уже отправлял про это слово
        sent?.let {
            val (status, color) = sentStatus(it)
            Text(stringResource(R.string.sent_word_line, status), style = MaterialTheme.typography.bodySmall, color = color)
        }
        // Отправлять может только суперадмин. Остальные видят «Предложить правку», она ведёт к заявке на роль
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canPropose) GlassChip(stringResource(R.string.report_title), false, Modifier.weight(1f), onClick = onReport)
            GlassChip(
                stringResource(if (editPending) R.string.sent_pending else R.string.propose_edit_short), false, Modifier.weight(1f),
                onClick = { if (!editPending) onPropose() }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tags(items: List<String>, background: Color, text: Color) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = text,
                modifier = Modifier
                    .clip(RoundedCornerShape(15.dp))
                    .background(background)
                    .padding(horizontal = 11.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun ExampleBlock(ex: DictionaryFormatter.Example) {
    val colors = Fr.colors
    val family: FontFamily = if (AppSettings.serifExamples) PtSerif else Inter
    val style = MaterialTheme.typography.bodyLarge.copy(fontFamily = family, fontSize = 16.sp, lineHeight = 24.sp, fontStyle = FontStyle.Italic)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        ex.la?.let { Text(it, style = style, color = colors.text) }
        ex.tg?.let { Text(it, style = style, color = colors.text) }
        ex.fa?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = Vazirmatn, fontSize = 17.sp, lineHeight = 28.sp),
                color = colors.text,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
        }
        ex.translation?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.muted) }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        SectionLabel(title)
        Spacer(Modifier.height(9.dp))
        content()
    }
}
