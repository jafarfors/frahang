package com.example.mypersiandictyak.screens.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.Rating
import com.example.mypersiandictyak.data.RoleException
import com.example.mypersiandictyak.data.RolesRepository
import com.example.mypersiandictyak.data.SupabaseProvider
import com.example.mypersiandictyak.ui.components.CenteredLoader
import com.example.mypersiandictyak.ui.components.AvatarView
import androidx.compose.foundation.layout.Spacer
import com.example.mypersiandictyak.ui.components.FormNote
import com.example.mypersiandictyak.ui.components.FormScreen
import com.example.mypersiandictyak.ui.components.PrimaryButton
import com.example.mypersiandictyak.ui.components.WarnCard
import com.example.mypersiandictyak.ui.components.roleErrorText
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.GlassCard
import io.github.jan.supabase.auth.auth
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// Рейтинг участников. Список пересчитывается на сервере раз в сутки, свои баллы показаны на эту минуту
@Composable
fun RatingScreen(onBack: () -> Unit, onSignIn: () -> Unit) {
    val signedIn = remember { SupabaseProvider.client.auth.currentUserOrNull() != null }
    var rating by remember { mutableStateOf<Rating?>(null) }
    var error by remember { mutableStateOf<RoleException?>(null) }

    LaunchedEffect(Unit) {
        if (!signedIn) return@LaunchedEffect
        try { rating = RolesRepository.leaderboard() } catch (e: RoleException) { error = e }
    }

    FormScreen(stringResource(R.string.rating_title), onBack) {
        if (!signedIn) {
            WarnCard(stringResource(R.string.rating_login))
            PrimaryButton(stringResource(R.string.sign_in), onSignIn)
            return@FormScreen
        }
        val r = rating
        when {
            error != null -> WarnCard(roleErrorText(error!!.error))
            r == null -> CenteredLoader()
            else -> {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.tasks_my_points, r.myPoints), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold), color = Fr.colors.text)
                    Text(
                        (r.myPlace?.let { stringResource(R.string.tasks_my_place, it) } ?: stringResource(R.string.tasks_no_place)) +
                            " · " + stringResource(R.string.rating_my_counts, r.mySent, r.myAccepted),
                        style = MaterialTheme.typography.bodySmall, color = Fr.colors.muted
                    )
                }
                if (r.top.isEmpty()) FormNote(stringResource(R.string.rating_empty))
                else GlassCard(Modifier.fillMaxWidth(), contentPadding = 8.dp) {
                    r.top.forEach { row ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (row.me) Fr.colors.chip else androidx.compose.ui.graphics.Color.Transparent)
                                .heightIn(min = 42.dp)
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                row.place.toString(),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (row.place <= 3) Fr.colors.accent else Fr.colors.label,
                                modifier = Modifier.width(40.dp)
                            )
                            AvatarView(row.avatar, row.flag, 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                row.username.ifBlank { stringResource(R.string.rating_no_name) } + if (row.me) " · " + stringResource(R.string.rating_you) else "",
                                style = MaterialTheme.typography.bodyLarge, color = Fr.colors.text,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                            )
                            Text(row.points.toString(), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = Fr.colors.text)
                        }
                    }
                }
                FormNote(
                    stringResource(R.string.rating_daily) +
                        (r.updatedAt?.let { " " + stringResource(R.string.rating_updated, date(it)) } ?: "")
                )
            }
        }
    }
}

private fun date(iso: String): String = runCatching {
    OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
}.getOrDefault(iso)
