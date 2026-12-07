package com.example.mypersiandictyak.screens.roles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.Role
import com.example.mypersiandictyak.data.RoleException
import com.example.mypersiandictyak.data.RolesRepository
import com.example.mypersiandictyak.ui.components.FormNote
import com.example.mypersiandictyak.ui.components.FormScreen
import com.example.mypersiandictyak.ui.components.FormSubtitle
import com.example.mypersiandictyak.ui.components.LabeledField
import com.example.mypersiandictyak.ui.components.PrimaryButton
import com.example.mypersiandictyak.ui.components.WarnCard
import com.example.mypersiandictyak.ui.components.roleErrorText
import com.example.mypersiandictyak.ui.theme.GlassChip
import com.example.mypersiandictyak.ui.theme.SectionLabel
import kotlinx.coroutines.launch

private val LEVELS = listOf("native" to R.string.level_native, "fluent" to R.string.level_fluent, "intermediate" to R.string.level_intermediate, "basic" to R.string.level_basic)

// Заявка на роль: решает владелец, ответ приходит уведомлением
@Composable
fun RoleRequestScreen(onBack: () -> Unit) {
    val status by RolesRepository.status.collectAsState()
    val current = status?.role ?: Role.USER
    var name by remember { mutableStateOf(TextFieldValue("")) }
    var profession by remember { mutableStateOf(TextFieldValue("")) }
    var level by remember { mutableStateOf<String?>(null) }
    var motivation by remember { mutableStateOf(TextFieldValue("")) }
    var contact by remember { mutableStateOf(TextFieldValue("")) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<RoleException?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { runCatching { RolesRepository.refresh() } }
    FormScreen(stringResource(R.string.request_title), onBack) {
        FormSubtitle(stringResource(R.string.request_text))
        val pending = status?.request
        if (pending != null) {
            WarnCard(stringResource(R.string.request_pending, roleName(Role.of(pending.wantedRole))))
            return@FormScreen
        }
        if (current == Role.SUPERADMIN) {
            WarnCard(stringResource(R.string.request_top_role))
            return@FormScreen
        }
        LabeledField(stringResource(R.string.request_name), name, { if (it.text.length <= 120) name = it }, capitalize = true)
        LabeledField(stringResource(R.string.request_profession), profession, { if (it.text.length <= 120) profession = it },
            placeholder = stringResource(R.string.request_profession_hint), capitalize = true)
        SectionLabel(stringResource(R.string.request_level))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            LEVELS.forEach { (key, res) -> GlassChip(stringResource(res), level == key, Modifier.weight(1f)) { level = key } }
        }
        LabeledField(stringResource(R.string.request_motivation), motivation, { if (it.text.length <= 1500) motivation = it },
            placeholder = stringResource(R.string.request_motivation_hint), singleLine = false, capitalize = true)
        LabeledField(stringResource(R.string.request_contact), contact, { if (it.text.length <= 200) contact = it },
            placeholder = stringResource(R.string.request_contact_hint))
        error?.let { WarnCard(roleErrorText(it.error, it.column)) }
        val ready = name.text.trim().length >= 3 && profession.text.trim().length >= 2 && level != null && motivation.text.trim().length >= 30
        PrimaryButton(
            stringResource(R.string.request_send),
            enabled = ready,
            loading = sending,
            onClick = {
                sending = true; error = null
                scope.launch {
                    try {
                        RolesRepository.submitRoleRequest(name.text, profession.text, level!!, motivation.text, contact.text)
                    } catch (e: RoleException) {
                        error = e
                    } finally {
                        sending = false
                    }
                }
            }
        )
        if (motivation.text.isNotEmpty() && motivation.text.trim().length < 30) FormNote(stringResource(R.string.request_motivation_short, motivation.text.trim().length))
        FormNote(stringResource(R.string.request_privacy))
    }
}

@Composable
fun roleName(role: Role): String = stringResource(
    when (role) {
        Role.USER -> R.string.role_user
        Role.SUPERADMIN -> R.string.role_superadmin
    }
)
