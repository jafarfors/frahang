package com.example.mypersiandictyak.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.Features
import com.example.mypersiandictyak.data.AppSettings
import com.example.mypersiandictyak.data.DictionaryFormatter
import com.example.mypersiandictyak.data.DictionaryWord
import com.example.mypersiandictyak.data.Script
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.GlassCard
import com.example.mypersiandictyak.ui.theme.Vazirmatn
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

// Отступы экранов словаря
object DictDimens {
    val Side = 16.dp
    val ItemGap = 8.dp
    val BottomBarHeight = 64.dp
    val BottomBarMargin = 16.dp
    // Сколько места оставить внизу списка, чтобы последняя строка не пряталась под меню
    val ContentBottomInset = BottomBarHeight + BottomBarMargin * 2 + 56.dp   // с запасом на системные кнопки
}

// Шапка: название и, если нужно, стрелка назад и крестик. Фона нет, виден общий фон темы
@Composable
fun AppHeader(onBack: (() -> Unit)? = null, onClose: (() -> Unit)? = null, title: String = stringResource(R.string.app_name)) {
    val colors = Fr.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(56.dp)
            .padding(horizontal = 8.dp)
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBackIos, stringResource(R.string.back), tint = colors.text, modifier = Modifier.size(20.dp))
            }
        }
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.text,
            modifier = Modifier
                .align(if (onBack == null && onClose == null) Alignment.CenterStart else Alignment.Center)
                .padding(horizontal = 8.dp)
        )
        if (onClose != null) {
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterEnd)) {
                Icon(Icons.Rounded.Close, stringResource(R.string.close), tint = colors.text, modifier = Modifier.size(24.dp))
            }
        }
    }
}

enum class Tab(val icon: ImageVector, val labelRes: Int) {
    Search(Icons.Rounded.Search, R.string.nav_search),
    Featured(Icons.Outlined.StarOutline, R.string.nav_featured),
    Profile(Icons.Outlined.Person, R.string.nav_profile),
    Settings(Icons.Rounded.Tune, R.string.nav_settings),
}

// Нижнее меню из стекла: то, что прокручивается под ним, размывается. На Android старше 12 просто полупрозрачное
@Composable
fun PillBottomBar(selected: Tab?, onSelect: (Tab) -> Unit, hazeState: HazeState, modifier: Modifier = Modifier, badge: Tab? = null) {
    val colors = Fr.colors
    val shape = RoundedCornerShape(34.dp)
    val glass = if (AppSettings.blur) {
        Modifier.hazeEffect(hazeState, HazeStyle(colors.ground, HazeTint(colors.glass), 28.dp, 0f))
    } else {
        Modifier.background(colors.panel)
    }
    Row(
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = DictDimens.BottomBarMargin)
            .clip(shape)
            .then(glass)
            .border(1.dp, colors.glassBorder, shape)
            .height(DictDimens.BottomBarHeight)
            .padding(horizontal = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Без аккаунтов (RuStore) вкладки профиля нет
        Tab.entries.filter { Features.accounts || it != Tab.Profile }.forEach { tab ->
            val isSelected = tab == selected
            Box(
                modifier = Modifier
                    .size(width = 64.dp, height = 50.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(if (isSelected) colors.selected else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onSelect(tab) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    tab.icon,
                    contentDescription = stringResource(tab.labelRes),
                    tint = if (isSelected) colors.onSelected else colors.text,
                    modifier = Modifier.size(24.dp)
                )
                // Точка: есть непрочитанное решение владельца
                if (tab == badge) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 9.dp, end = 15.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(colors.accent)
                    )
                }
            }
        }
    }
}

// Слово в выбранных письменностях: латиница и кириллица слева, арабица справа
@Composable
fun WordTitle(word: DictionaryWord, big: Boolean = false, modifier: Modifier = Modifier) {
    val colors = Fr.colors
    val scripts = AppSettings.scripts
    val latin = if (Script.LA in scripts) DictionaryFormatter.word(word, Script.LA) else ""
    val tajik = if (Script.TG in scripts) DictionaryFormatter.word(word, Script.TG) else ""
    val arabic = if (Script.FA in scripts) DictionaryFormatter.word(word, Script.FA) else ""
    val left = latin.ifEmpty { tajik }
    val second = if (latin.isNotEmpty()) tajik else ""
    val size = if (big) 30.sp else 17.sp
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                left,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = size, lineHeight = size * 1.2f, fontWeight = FontWeight.SemiBold),
                color = colors.text,
                maxLines = if (big) 3 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (arabic.isNotEmpty()) {
                Spacer(Modifier.width(10.dp))
                Text(
                    arabic,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = Vazirmatn,
                        fontSize = if (big) 30.sp else 19.sp,
                        lineHeight = if (big) 40.sp else 26.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = colors.text,
                    maxLines = if (big) 3 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (second.isNotEmpty()) {
            Text(second, style = MaterialTheme.typography.bodyLarge.copy(fontSize = if (big) 18.sp else 15.sp), color = colors.muted)
        }
    }
}

// Строка результата: слово и переводы на выбранных языках
@Composable
fun WordListItem(word: DictionaryWord, onClick: () -> Unit) {
    val colors = Fr.colors
    val translation = DictionaryFormatter.translations(word, AppSettings.translations).joinToString(" · ")
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = DictDimens.Side),
        corner = 22.dp,
        onClick = onClick,
        contentPadding = 14.dp
    ) {
        WordTitle(word)
        Spacer(Modifier.height(2.dp))
        Text(
            translation.ifEmpty { stringResource(R.string.no_translation) },
            style = MaterialTheme.typography.bodyMedium,
            color = if (translation.isEmpty()) colors.label else colors.muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CenteredLoader() {
    Box(Modifier.fillMaxSize().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
        FrahangLoader(size = 72.dp)
    }
}

@Composable
fun CenteredMessage(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = Fr.colors
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 40.dp)
            .padding(bottom = DictDimens.ContentBottomInset),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (icon != null) {
            Icon(icon, null, tint = colors.label, modifier = Modifier.size(72.dp))
            Spacer(Modifier.height(16.dp))
        }
        Text(text, style = MaterialTheme.typography.bodyLarge, color = colors.muted, textAlign = TextAlign.Center)
        if (actionText != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionText, color = colors.text, fontWeight = FontWeight.Bold) }
        }
    }
}

// Блок "войдите, чтобы…" для гостя (Избранное и Профиль)
@Composable
fun SignInPrompt(onSignIn: () -> Unit, onSignUp: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = AuthDimens.SidePadding)
            .padding(bottom = DictDimens.ContentBottomInset),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(R.string.login_required_title),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = Fr.colors.text
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.login_required_text),
            style = MaterialTheme.typography.bodyLarge,
            color = Fr.colors.muted,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(28.dp))
        PromptButton(stringResource(R.string.sign_in), filled = true, onClick = onSignIn)
        Spacer(Modifier.height(12.dp))
        PromptButton(stringResource(R.string.sign_up), filled = false, onClick = onSignUp)
    }
}

@Composable
private fun PromptButton(text: String, filled: Boolean, onClick: () -> Unit) {
    val colors = Fr.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(CircleShape)
            .background(if (filled) colors.selected else colors.chip)
            .border(1.dp, if (filled) colors.selected else colors.chipBorder, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp), color = if (filled) colors.onSelected else colors.text)
    }
}
