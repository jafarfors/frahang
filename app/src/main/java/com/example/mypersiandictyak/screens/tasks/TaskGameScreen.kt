package com.example.mypersiandictyak.screens.tasks

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.DictionaryFormatter
import com.example.mypersiandictyak.data.DictionaryWord
import com.example.mypersiandictyak.data.RoleError
import com.example.mypersiandictyak.data.RoleException
import com.example.mypersiandictyak.data.RolesRepository
import com.example.mypersiandictyak.data.SpellCheck
import com.example.mypersiandictyak.data.SupabaseProvider
import com.example.mypersiandictyak.data.Translation
import com.example.mypersiandictyak.data.local.LocalDictionary
import com.example.mypersiandictyak.data.proposalFields
import com.example.mypersiandictyak.ui.components.CenteredLoader
import com.example.mypersiandictyak.ui.components.FormNote
import com.example.mypersiandictyak.ui.components.FormScreen
import com.example.mypersiandictyak.ui.components.FormSubtitle
import com.example.mypersiandictyak.ui.components.LabeledField
import com.example.mypersiandictyak.ui.components.PrimaryButton
import com.example.mypersiandictyak.ui.components.SecondaryButton
import com.example.mypersiandictyak.ui.components.SpellIssues
import com.example.mypersiandictyak.ui.components.WarnCard
import com.example.mypersiandictyak.ui.components.WordTitle
import com.example.mypersiandictyak.ui.components.roleErrorText
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.GlassCard
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.launch

// Мини-игра: слова идут одно за другим.
// addEnglish = false: «Проверить слово» — верно, есть ошибка или пропустить.
// addEnglish = true: «Добавить английский перевод» — слову без перевода пишут английское слово.
@Composable
fun TaskGameScreen(addEnglish: Boolean, onBack: () -> Unit, onReport: (Long) -> Unit, onSignIn: () -> Unit) {
    val signedIn = remember { SupabaseProvider.client.auth.currentUserOrNull() != null }
    val status by RolesRepository.status.collectAsState()
    val queue = remember { mutableStateListOf<DictionaryWord>() }
    var loaded by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }       // растёт, когда очередь кончилась и нужна новая порция
    var done by remember { mutableIntStateOf(0) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<RoleException?>(null) }
    var answer by remember { mutableStateOf(TextFieldValue("")) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(round) {
        if (signedIn && round == 0) runCatching { RolesRepository.refresh() }
        runCatching { RolesRepository.refreshHistory() }
        val checked = RolesRepository.checked.value
        val sentIds = RolesRepository.history.value.mapNotNull { it.wordId }.toSet()
        queue.addAll(LocalDictionary.randomWords(addEnglish, 40).filter { it.id !in checked && it.id !in sentIds }.take(20))
        loaded = true
    }

    fun next() {
        answer = TextFieldValue("")
        error = null
        if (queue.isNotEmpty()) queue.removeAt(0)
        if (queue.isEmpty()) { loaded = false; round++ }
    }

    // Отправка ответа. «Уже отправляли» и «слова уже нет» не ошибка для игры: просто следующее слово
    fun send(block: suspend () -> Unit) {
        sending = true; error = null
        scope.launch {
            try {
                block()
                done++
                next()
            } catch (e: RoleException) {
                if (e.error == RoleError.ALREADY_SENT || e.error == RoleError.NO_WORD || e.error == RoleError.NO_CHANGE) next() else error = e
            } finally {
                sending = false
            }
        }
    }

    FormScreen(stringResource(if (addEnglish) R.string.task_english_title else R.string.task_check_title), onBack) {
        if (!signedIn) {
            WarnCard(stringResource(R.string.tasks_login))
            PrimaryButton(stringResource(R.string.sign_in), onSignIn)
            return@FormScreen
        }
        val word = queue.firstOrNull()
        if (!loaded) { CenteredLoader(); return@FormScreen }
        if (word == null) { FormNote(stringResource(R.string.task_no_words)); return@FormScreen }

        FormSubtitle(stringResource(if (addEnglish) R.string.task_english_hint else R.string.task_check_hint))

        GlassCard(Modifier.fillMaxWidth()) {
            WordTitle(word, big = true)
            val translations = DictionaryFormatter.translations(word, Translation.entries.toSet())
            if (translations.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                translations.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, color = Fr.colors.text) }
            }
            val synonyms = word.synonymsPerLa.orEmpty().zip(word.synonymsPerFa.orEmpty()).take(4)
            if (synonyms.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(synonyms.joinToString(", ") { (a, b) -> "$a $b" }, style = MaterialTheme.typography.bodySmall, color = Fr.colors.label)
            }
        }

        error?.let { WarnCard(roleErrorText(it.error, it.column)) }
        val noLimit = status?.left == 0

        if (addEnglish) {
            val issues = SpellCheck.check("english", answer.text)
            LabeledField(
                stringResource(R.string.field_english), answer, { answer = it; error = null },
                placeholder = stringResource(R.string.hint_english), isError = issues.any { it.error }
            )
            SpellIssues(issues) {}
            PrimaryButton(
                stringResource(R.string.propose_send),
                enabled = answer.text.isNotBlank() && issues.none { it.error } && !noLimit,
                loading = sending,
                onClick = {
                    val text = answer.text
                    send { RolesRepository.submitProposal("edit", word.id, proposalFields(mapOf("english" to text.trim())), "") }
                }
            )
            SecondaryButton(stringResource(R.string.task_skip), { next() })
        } else {
            PrimaryButton(
                stringResource(R.string.task_correct), enabled = !noLimit, loading = sending,
                onClick = { send { RolesRepository.submitCheck(word.id) } }
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(stringResource(R.string.task_wrong), { val id = word.id; next(); onReport(id) }, Modifier.weight(1f))
                SecondaryButton(stringResource(R.string.task_skip), { next() }, Modifier.weight(1f))
            }
        }

        if (noLimit) FormNote(stringResource(R.string.role_err_limit), Fr.colors.accent)
        FormNote(
            stringResource(R.string.task_done, done) +
                (status?.let { " " + stringResource(R.string.role_left_today, it.left, it.limit) } ?: "")
        )
    }
}
