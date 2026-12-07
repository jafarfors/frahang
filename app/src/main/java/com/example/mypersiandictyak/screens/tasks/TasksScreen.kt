package com.example.mypersiandictyak.screens.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.Rating
import com.example.mypersiandictyak.data.RoleException
import com.example.mypersiandictyak.data.RolesRepository
import com.example.mypersiandictyak.data.SupabaseProvider
import com.example.mypersiandictyak.ui.components.FormNote
import com.example.mypersiandictyak.ui.components.FormScreen
import com.example.mypersiandictyak.ui.components.FormSubtitle
import com.example.mypersiandictyak.ui.components.PrimaryButton
import com.example.mypersiandictyak.ui.components.WarnCard
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.GlassCard
import com.example.mypersiandictyak.ui.theme.SectionLabel
import io.github.jan.supabase.auth.auth

// Раздел заданий: чем пользователь может помочь словарю и сколько баллов за это даётся
@Composable
fun TasksScreen(
    onBack: () -> Unit,
    onCheckGame: () -> Unit,
    onEnglishGame: () -> Unit,
    onAddWord: () -> Unit,
    onRating: () -> Unit,
    onSignIn: () -> Unit,
) {
    val signedIn = remember { SupabaseProvider.client.auth.currentUserOrNull() != null }
    val status by RolesRepository.status.collectAsState()
    var rating by remember { mutableStateOf<Rating?>(null) }

    LaunchedEffect(Unit) {
        if (!signedIn) return@LaunchedEffect
        runCatching { RolesRepository.refresh() }
        rating = try { RolesRepository.leaderboard() } catch (e: RoleException) { null }
    }

    FormScreen(stringResource(R.string.tasks_title), onBack) {
        FormSubtitle(stringResource(R.string.tasks_text))
        if (!signedIn) {
            WarnCard(stringResource(R.string.tasks_login))
            PrimaryButton(stringResource(R.string.sign_in), onSignIn)
        } else {
            GlassCard(Modifier.fillMaxWidth(), onClick = onRating) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.EmojiEvents, null, tint = Fr.colors.accent, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.tasks_my_points, rating?.myPoints ?: 0),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 19.sp),
                            color = Fr.colors.text
                        )
                        Text(
                            rating?.myPlace?.let { stringResource(R.string.tasks_my_place, it) } ?: stringResource(R.string.tasks_no_place),
                            style = MaterialTheme.typography.bodySmall, color = Fr.colors.muted
                        )
                    }
                }
            }
            status?.let { FormNote(stringResource(R.string.role_left_today, it.left, it.limit)) }
        }

        SectionLabel(stringResource(R.string.tasks_games))
        TaskCard(Icons.Rounded.FactCheck, stringResource(R.string.task_check_title), stringResource(R.string.task_check_text), "+1", onCheckGame)
        TaskCard(Icons.Rounded.Translate, stringResource(R.string.task_english_title), stringResource(R.string.task_english_text), "+1 … +11", onEnglishGame)
        TaskCard(Icons.Rounded.Add, stringResource(R.string.propose_new_title), stringResource(R.string.task_new_text), "+1 … +11", onAddWord)

        Spacer(Modifier.height(2.dp))
        SectionLabel(stringResource(R.string.tasks_points_title))
        GlassCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PointsRow("+1", stringResource(R.string.points_sent))
                PointsRow("+5", stringResource(R.string.points_partly))
                PointsRow("+10", stringResource(R.string.points_full))
            }
        }
        FormNote(stringResource(R.string.rating_daily))
    }
}

@Composable
private fun TaskCard(icon: ImageVector, title: String, text: String, points: String, onClick: () -> Unit) {
    val colors = Fr.colors
    GlassCard(Modifier.fillMaxWidth(), corner = 22.dp, onClick = onClick, contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = colors.text, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.text)
                Text(text, style = MaterialTheme.typography.bodySmall, color = colors.muted)
            }
            Spacer(Modifier.width(8.dp))
            Text(points, style = MaterialTheme.typography.labelLarge, color = colors.accent)
        }
    }
}

@Composable
private fun PointsRow(points: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(points, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = Fr.colors.accent, modifier = Modifier.width(48.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Fr.colors.text)
    }
}
