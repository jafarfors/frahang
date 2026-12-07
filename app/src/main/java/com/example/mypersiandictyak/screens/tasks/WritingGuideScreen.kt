package com.example.mypersiandictyak.screens.tasks

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.Features
import com.example.mypersiandictyak.ui.components.FormScreen
import com.example.mypersiandictyak.ui.components.FormSubtitle
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.GlassCard
import com.example.mypersiandictyak.ui.theme.SectionLabel
import com.example.mypersiandictyak.ui.theme.Vazirmatn

// Буква латиницы, таджикская буква и пример в трёх письменностях (правила: tools/transcription/RULES.md)
private class Letter(val la: String, val tg: String, val exLa: String, val exFa: String, val exTg: String)

private val VOWELS = listOf(
    Letter("a", "а", "zan", "زن", "зан"),
    Letter("â", "о", "kétâb", "کتاب", "китоб"),
    Letter("á", "а", "haftá", "هفته", "ҳафта"),
    Letter("é", "и", "dél", "دل", "дил"),
    Letter("é", "е", "péš", "پیش", "пеш"),
    Letter("e", "е", "telefun", "تلفن", "телефун"),
    Letter("i", "и", "zamin", "زمین", "замин"),
    Letter("í", "ӣ", "kétâbí", "کتابی", "китобӣ"),
    Letter("u", "у", "gul", "گل", "гул"),
    Letter("ú", "ӯ", "dúst", "دوست", "дӯст"),
)
private val CONSONANTS = listOf(
    Letter("š", "ш", "šab", "شب", "шаб"),
    Letter("č", "ч", "čášm", "چشم", "чашм"),
    Letter("ž", "ж", "nážâd", "نژاد", "нажод"),
    Letter("ğ", "ғ", "bâğ", "باغ", "боғ"),
    Letter("x", "х", "xâná", "خانه", "хона"),
    Letter("q", "қ", "qalam", "قلم", "қалам"),
    Letter("j", "ҷ", "jân", "جان", "ҷон"),
    Letter("h", "ҳ", "râh", "راه", "роҳ"),
    Letter("‘", "ъ", "šé‘r", "شعر", "шеър"),
    Letter("y", "й", "yâr", "یار", "ёр"),
    Letter("v", "в", "vaqt", "وقت", "вақт"),
)

// Справка: как писать слова латиницей, арабицей и кириллицей, чтобы владельцу не пришлось исправлять
@Composable
fun WritingGuideScreen(onBack: () -> Unit) {
    FormScreen(stringResource(R.string.guide_title), onBack) {
        // Без аккаунтов (RuStore) слова не отправляют: справка только о том, как слова пишутся и читаются
        val send = Features.accounts
        FormSubtitle(stringResource(if (send) R.string.guide_intro else R.string.guide_intro_offline))

        Section(R.string.guide_general_title, if (send) R.string.guide_general else R.string.guide_general_offline)

        SectionLabel(stringResource(R.string.guide_latin_title))
        GlassCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.guide_vowels), style = MaterialTheme.typography.titleMedium, color = Fr.colors.text)
            Spacer(Modifier.height(4.dp))
            VOWELS.forEach { LetterLine(it) }
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.guide_consonants), style = MaterialTheme.typography.titleMedium, color = Fr.colors.text)
            Spacer(Modifier.height(4.dp))
            CONSONANTS.forEach { LetterLine(it) }
        }
        Body(R.string.guide_latin)

        Section(R.string.guide_arabic_title, if (send) R.string.guide_arabic else R.string.guide_arabic_offline)
        Section(R.string.guide_cyrillic_title, if (send) R.string.guide_cyrillic else R.string.guide_cyrillic_offline)
        if (send) Section(R.string.guide_source_title, R.string.guide_source)
    }
}

@Composable
private fun Section(title: Int, body: Int) {
    SectionLabel(stringResource(title))
    Body(body)
}

@Composable
private fun Body(text: Int) {
    GlassCard(Modifier.fillMaxWidth()) {
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp), color = Fr.colors.text)
    }
}

@Composable
private fun LetterLine(l: Letter) {
    val colors = Fr.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(l.la, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.accent, modifier = Modifier.width(26.dp))
        Text(l.tg, style = MaterialTheme.typography.titleMedium, color = colors.muted, modifier = Modifier.width(26.dp))
        Column(Modifier.weight(1f)) {
            Text("${l.exLa} · ${l.exTg}", style = MaterialTheme.typography.bodyMedium, color = colors.text)
        }
        Text(l.exFa, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = Vazirmatn), color = colors.text, textAlign = TextAlign.End)
    }
}
