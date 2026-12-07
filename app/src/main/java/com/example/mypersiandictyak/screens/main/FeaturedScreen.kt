package com.example.mypersiandictyak.screens.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.FavoritesRepository
import com.example.mypersiandictyak.data.FavoritesViewModel
import com.example.mypersiandictyak.data.LoadState
import com.example.mypersiandictyak.ui.components.AppHeader
import com.example.mypersiandictyak.ui.components.CenteredLoader
import com.example.mypersiandictyak.ui.components.CenteredMessage
import com.example.mypersiandictyak.ui.components.DictDimens
import com.example.mypersiandictyak.ui.components.SignInPrompt
import com.example.mypersiandictyak.ui.components.WordListItem

// Для этого экрана в Figma нет макета — собран из элементов экрана поиска
@Composable
fun FeaturedScreen(
    isSignedIn: Boolean,
    onWordClick: (Long) -> Unit,
    onSignIn: () -> Unit,
    onSignUp: () -> Unit,
    vm: FavoritesViewModel = viewModel(),
) {
    val state by vm.words.collectAsStateWithLifecycle()
    val ids by FavoritesRepository.ids.collectAsStateWithLifecycle()

    // Перезагружаем, когда меняется набор избранного (сняли звёздочку в карточке)
    LaunchedEffect(isSignedIn, ids) { if (isSignedIn) vm.load() }

    Column(Modifier.fillMaxSize()) {
        AppHeader(title = stringResource(R.string.featured_title))
        if (!isSignedIn) {
            SignInPrompt(onSignIn, onSignUp)
            return@Column
        }
        ScriptAndTranslationChips(Modifier.padding(horizontal = DictDimens.Side, vertical = 6.dp))
        Box(Modifier.weight(1f)) {
            when (val s = state) {
                LoadState.Loading -> CenteredLoader()
                LoadState.Failed -> CenteredMessage(
                    stringResource(R.string.search_failed),
                    actionText = stringResource(R.string.retry),
                    onAction = vm::load
                )
                is LoadState.Ready -> if (s.data.isEmpty()) {
                    CenteredMessage(stringResource(R.string.featured_empty), icon = Icons.Rounded.StarOutline)
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(top = 4.dp, bottom = DictDimens.ContentBottomInset),
                        verticalArrangement = Arrangement.spacedBy(DictDimens.ItemGap)
                    ) {
                        items(s.data, key = { it.id }) { word ->
                            WordListItem(word) { onWordClick(word.id) }
                        }
                    }
                }
            }
        }
    }
}
