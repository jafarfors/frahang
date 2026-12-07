package com.example.mypersiandictyak.screens.roles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.DictionaryRepository
import com.example.mypersiandictyak.data.DictionaryWord
import com.example.mypersiandictyak.data.ReportTopic
import com.example.mypersiandictyak.data.RoleException
import com.example.mypersiandictyak.data.RolesRepository
import com.example.mypersiandictyak.ui.components.FormNote
import com.example.mypersiandictyak.ui.components.FormScreen
import com.example.mypersiandictyak.ui.components.FormSubtitle
import com.example.mypersiandictyak.ui.components.LabeledField
import com.example.mypersiandictyak.ui.components.OptionButton
import com.example.mypersiandictyak.ui.components.SuperadminOnly
import com.example.mypersiandictyak.ui.components.PrimaryButton
import com.example.mypersiandictyak.ui.components.WarnCard
import com.example.mypersiandictyak.ui.components.roleErrorText
import com.example.mypersiandictyak.ui.theme.Fr
import kotlinx.coroutines.launch

private val TOPIC_LABELS = mapOf(
    ReportTopic.NOT_IRANIAN to R.string.report_not_iranian,
    ReportTopic.IRANIAN to R.string.report_iranian,
    ReportTopic.TRANSLATION to R.string.report_translation,
    ReportTopic.SPELLING to R.string.report_spelling,
    ReportTopic.EXAMPLE to R.string.report_example,
    ReportTopic.DUPLICATE to R.string.report_duplicate,
    ReportTopic.OTHER to R.string.report_other,
)

// Сообщить об ошибке в слове. Названий столбцов пользователь не видит
@Composable
fun ReportScreen(wordId: Long, onBack: () -> Unit, onRoleRequest: () -> Unit = {}) {
    val status by RolesRepository.status.collectAsState()
    val history by RolesRepository.history.collectAsState()
    var word by remember { mutableStateOf<DictionaryWord?>(null) }
    var topic by rememberSaveable { mutableStateOf<ReportTopic?>(null) }
    var comment by remember { mutableStateOf(TextFieldValue("")) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<RoleException?>(null) }
    var sent by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(wordId) {
        word = runCatching { DictionaryRepository().getWord(wordId) }.getOrNull()
        runCatching { RolesRepository.refresh() }
    }

    FormScreen(stringResource(R.string.report_title), onBack) {
        word?.let { w -> FormSubtitle(stringResource(R.string.report_word, listOfNotNull(w.persianLa, w.persianFa).joinToString(" · "))) }
        if (sent) {
            WarnCard(stringResource(R.string.report_sent))
            PrimaryButton(stringResource(R.string.back), onBack)
            return@FormScreen
        }
        if (status != null && status?.role?.canPropose != true) { SuperadminOnly(onRoleRequest); return@FormScreen }
        // Тему, по которой обращение уже отправлено, второй раз не выбрать
        ReportTopic.entries.forEach { t ->
            val done = history.any { it.kind == "report" && it.wordId == wordId && it.topic == t.key }
            OptionButton(
                stringResource(TOPIC_LABELS.getValue(t)) + if (done) " · " + stringResource(R.string.sent_already_short) else "",
                topic == t
            ) { if (!done) { topic = t; error = null } }
        }
        LabeledField(
            label = stringResource(if (topic == ReportTopic.OTHER) R.string.report_comment_required else R.string.report_comment),
            value = comment,
            onValueChange = { if (it.text.length <= 1000) comment = it },
            placeholder = stringResource(R.string.report_comment_hint),
            singleLine = false,
            capitalize = true,
            isError = topic == ReportTopic.OTHER && comment.text.isBlank() && error != null,
        )
        error?.let { WarnCard(roleErrorText(it.error, it.column)) }
        val ready = topic != null && (topic != ReportTopic.OTHER || comment.text.isNotBlank()) && status?.left != 0
        PrimaryButton(
            stringResource(R.string.report_send),
            enabled = ready,
            loading = sending,
            onClick = {
                val t = topic ?: return@PrimaryButton
                sending = true
                error = null
                scope.launch {
                    try {
                        RolesRepository.submitReport(wordId, t, comment.text)
                        sent = true
                    } catch (e: RoleException) {
                        error = e
                    } finally {
                        sending = false
                    }
                }
            }
        )
        status?.let { FormNote(stringResource(R.string.role_left_today, it.left, it.limit), if (it.left == 0) Fr.colors.accent else Fr.colors.label) }
    }
}
