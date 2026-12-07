package com.example.mypersiandictyak.screens.roles

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.RolesRepository
import com.example.mypersiandictyak.data.SentItem
import com.example.mypersiandictyak.ui.components.CenteredLoader
import com.example.mypersiandictyak.ui.components.FormNote
import com.example.mypersiandictyak.ui.components.FormScreen
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.GlassCard
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// Всё, что пользователь отправлял, и решение владельца. Отправленное второй раз не отправить
@Composable
fun SentHistoryScreen(onBack: () -> Unit, onOpenWord: (Long) -> Unit) {
    val items by RolesRepository.history.collectAsState()
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { RolesRepository.refreshHistory() }; loaded = true }

    FormScreen(stringResource(R.string.sent_title), onBack) {
        when {
            !loaded && items.isEmpty() -> CenteredLoader()
            items.isEmpty() -> FormNote(stringResource(R.string.sent_empty))
            else -> items.forEach { SentRow(it, onOpenWord) }
        }
    }
}

@Composable
private fun SentRow(item: SentItem, onOpenWord: (Long) -> Unit) {
    val colors = Fr.colors
    val (statusText, statusColor) = sentStatus(item)
    GlassCard(Modifier.fillMaxWidth(), corner = 20.dp, contentPadding = 14.dp, onClick = item.wordId?.let { { onOpenWord(it) } }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                listOfNotNull(item.persianLa, item.persianFa).joinToString(" · ").ifEmpty { "—" },
                style = MaterialTheme.typography.titleMedium, color = colors.text, modifier = Modifier.weight(1f)
            )
            Text(statusText, style = MaterialTheme.typography.labelLarge, color = statusColor)
        }
        Spacer(Modifier.height(2.dp))
        Text(sentKind(item) + " · " + date(item.createdAt), style = MaterialTheme.typography.bodySmall, color = colors.label)
    }
}

@Composable
fun sentStatus(item: SentItem): Pair<String, Color> = when (item.status) {
    "approved" -> stringResource(R.string.sent_approved) to Color(0xFF5BC98C)
    "fixed" -> stringResource(R.string.sent_fixed) to Color(0xFF5BC98C)
    "rejected" -> stringResource(R.string.sent_rejected) to MaterialTheme.colorScheme.error
    else -> stringResource(R.string.sent_pending) to Fr.colors.accent
}

@Composable
private fun sentKind(item: SentItem): String = stringResource(
    when (item.kind) {
        "report" -> R.string.sent_kind_report
        "new" -> R.string.sent_kind_new
        "delete" -> R.string.sent_kind_delete
        else -> R.string.sent_kind_edit
    }
)

private fun date(iso: String): String = runCatching {
    OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
}.getOrDefault(iso.take(10))
