package com.example.mypersiandictyak.screens.roles

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.AppNotification
import com.example.mypersiandictyak.data.RoleException
import com.example.mypersiandictyak.data.RolesRepository
import com.example.mypersiandictyak.ui.components.CenteredLoader
import com.example.mypersiandictyak.ui.components.FormNote
import com.example.mypersiandictyak.ui.components.FormScreen
import com.example.mypersiandictyak.ui.components.WarnCard
import com.example.mypersiandictyak.ui.components.roleErrorText
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.GlassCard
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// Решения владельца по обращениям и заявкам. Открыли экран — уведомления прочитаны
@Composable
fun NotificationsScreen(onBack: () -> Unit) {
    var items by remember { mutableStateOf<List<AppNotification>?>(null) }
    var error by remember { mutableStateOf<RoleException?>(null) }

    LaunchedEffect(Unit) {
        try {
            items = RolesRepository.notifications()
            if (items!!.any { it.readAt == null }) RolesRepository.markNotificationsRead()
        } catch (e: RoleException) {
            error = e
        }
    }

    FormScreen(stringResource(R.string.notifications_title), onBack) {
        val list = items
        when {
            error != null -> WarnCard(roleErrorText(error!!.error))
            list == null -> CenteredLoader()
            list.isEmpty() -> FormNote(stringResource(R.string.notifications_empty))
            else -> list.forEach { n ->
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(date(n.createdAt), style = MaterialTheme.typography.labelMedium, color = if (n.readAt == null) Fr.colors.accent else Fr.colors.label)
                    Spacer(Modifier.height(4.dp))
                    Text(n.body, style = MaterialTheme.typography.bodyMedium, color = Fr.colors.text)
                }
            }
        }
    }
}

private fun date(iso: String): String = runCatching {
    OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
}.getOrDefault(iso)
