package com.example.mypersiandictyak.screens.main

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.ui.theme.Fr

private const val OFL = "https://openfontlicense.org"

// Лицензии: шрифты (SIL OFL 1.1 требует copyright и текст лицензии) и аватарки.
// Раздел о данных словаря (OpenRussian, EXC, Шахнаме) убран по решению автора 2026-11-13,
// хотя их лицензии требуют указывать источник, пока данные в словаре (автор предупреждён)
@Composable
fun SourcesDialog(onDismiss: () -> Unit) {
    var showOfl by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok), color = Fr.colors.text) } },
        title = { Text(stringResource(R.string.sources_title), color = Fr.colors.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Heading(stringResource(R.string.licenses_fonts_title))
                Source(stringResource(R.string.licenses_fonts_text))
                SourceLink(stringResource(R.string.sources_link_ofl), OFL)
                TextButton(onClick = { showOfl = true }) { Text(stringResource(R.string.licenses_ofl_text), color = Fr.colors.text) }
                Spacer(Modifier.height(12.dp))
                Heading(stringResource(R.string.licenses_avatars_title))
                Source(stringResource(R.string.licenses_avatars_text))
            }
        },
    )

    if (showOfl) LicenseTextDialog("SIL Open Font License 1.1", R.raw.ofl_1_1, onDismiss = { showOfl = false })
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = Fr.colors.text, modifier = Modifier.padding(bottom = 4.dp))
}

@Composable
private fun Source(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Fr.colors.text)
}

@Composable
private fun SourceLink(label: String, url: String) {
    val uriHandler = LocalUriHandler.current
    TextButton(onClick = { uriHandler.openUri(url) }) { Text(label, color = Fr.colors.text) }
}

@Composable
private fun LicenseTextDialog(title: String, raw: Int, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val text = remember(raw) { context.resources.openRawResource(raw).bufferedReader().use { it.readText() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok), color = Fr.colors.text) } },
        title = { Text(title, color = Fr.colors.text) },
        text = {
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = Fr.colors.text,
                modifier = Modifier.verticalScroll(rememberScrollState())
            )
        },
    )
}
