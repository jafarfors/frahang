package com.example.mypersiandictyak.screens.main

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.SelectableDates
import com.example.mypersiandictyak.ui.components.AvatarPickerDialog
import com.example.mypersiandictyak.ui.components.AvatarView
import com.example.mypersiandictyak.ui.components.CountryPickerDialog
import com.example.mypersiandictyak.ui.components.countryName
import com.example.mypersiandictyak.ui.components.flagEmoji
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.data.Profile
import com.example.mypersiandictyak.data.ProfileViewModel
import com.example.mypersiandictyak.data.Role
import com.example.mypersiandictyak.data.RolesRepository
import com.example.mypersiandictyak.screens.roles.roleName
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.VerifiedUser
import com.example.mypersiandictyak.ui.components.AppHeader
import com.example.mypersiandictyak.ui.components.CenteredLoader
import com.example.mypersiandictyak.ui.components.DictDimens
import com.example.mypersiandictyak.ui.components.SignInPrompt
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.GlassCard
import com.example.mypersiandictyak.ui.theme.SectionLabel
import com.example.mypersiandictyak.ui.theme.ErrorRed
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

// Отступ строк профиля от краёв. В макете у двух блоков он разный (60 и 40 px) — выровнено.

private enum class EditField { Username, BirthDate, Gender, Phone, Avatar, Flag, Country, City }

@Composable
fun ProfileScreen(
    isSignedIn: Boolean,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onChangePassword: () -> Unit,
    onFeatured: () -> Unit,
    onSignIn: () -> Unit,
    onSignUp: () -> Unit,
    onNotifications: () -> Unit = {},
    onRoleRequest: () -> Unit = {},
    onTasks: () -> Unit = {},
    onRating: () -> Unit = {},
    onGuide: () -> Unit = {},
    onSent: () -> Unit = {},
    vm: ProfileViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val roleStatus by RolesRepository.status.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editing by remember { mutableStateOf<EditField?>(null) }
    var showHelp by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }

    LaunchedEffect(isSignedIn) { if (isSignedIn) { vm.load(); runCatching { RolesRepository.refresh() } } }


    Column(Modifier.fillMaxSize()) {
        AppHeader(onBack = onBack, onClose = onClose, title = stringResource(R.string.nav_profile))
        if (!isSignedIn) {
            SignInPrompt(onSignIn, onSignUp)
            return@Column
        }
        if (state.loading) {
            CenteredLoader()
            return@Column
        }
        val profile = state.profile ?: Profile(id = "")
        val colors = Fr.colors

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DictDimens.Side)
                .padding(bottom = DictDimens.ContentBottomInset),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    // Нарисованная аватарка с флагом. Нажатие открывает выбор
                    Box(contentAlignment = Alignment.BottomEnd) {
                        AvatarView(
                            profile.avatar, profile.flag, 128.dp,
                            Modifier.clip(CircleShape).clickable(onClickLabel = stringResource(R.string.avatar_title)) { editing = EditField.Avatar }
                        )
                        if (state.saving) CircularProgressIndicator(color = colors.text, modifier = Modifier.align(Alignment.Center))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        profile.username?.takeIf { it.isNotBlank() } ?: state.email.substringBefore("@"),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.text,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { editing = EditField.Username }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                    Text(state.email, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                }
            }

            GlassCard(Modifier.fillMaxWidth()) {
                SectionLabel(stringResource(R.string.profile_data))
                Spacer(Modifier.height(4.dp))
                InfoRow(stringResource(R.string.birth_label), profile.birthDate?.let(::formatDate)) { editing = EditField.BirthDate }
                InfoRow(
                    stringResource(R.string.gender_label),
                    when (profile.gender) {
                        "male" -> stringResource(R.string.gender_male)
                        "female" -> stringResource(R.string.gender_female)
                        else -> null
                    }
                ) { editing = EditField.Gender }
                InfoRow(stringResource(R.string.phone_label), profile.phone) { editing = EditField.Phone }
                InfoRow(stringResource(R.string.country_label), profile.country?.let { listOfNotNull(flagEmoji(it), countryName(it)).joinToString(" ") }) { editing = EditField.Country }
                InfoRow(stringResource(R.string.city_label), profile.city) { editing = EditField.City }
                InfoRow(stringResource(R.string.flag_label), flagEmoji(profile.flag)) { editing = EditField.Flag }
            }

            GlassCard(Modifier.fillMaxWidth()) {
                SectionLabel(stringResource(R.string.settings_account))
                Spacer(Modifier.height(4.dp))
                ActionRow(Icons.Rounded.StarOutline, stringResource(R.string.featured_words), trailing = state.favoritesCount.toString(), onClick = onFeatured)
                ActionRow(Icons.Rounded.Lock, stringResource(R.string.change_password), onClick = onChangePassword)
                ActionRow(Icons.AutoMirrored.Rounded.HelpOutline, stringResource(R.string.help), onClick = { showHelp = true })
            }

            // Роль и участие в словаре. Всё считает сервер: роль, остаток действий, заявка
            roleStatus?.let { rs ->
                GlassCard(Modifier.fillMaxWidth()) {
                    SectionLabel(stringResource(R.string.role_section))
                    Spacer(Modifier.height(4.dp))
                    InfoRow(stringResource(R.string.role_label), roleName(rs.role), null)
                    InfoRow(stringResource(R.string.role_today), "${rs.left} / ${rs.limit}", null)
                    ActionRow(Icons.Rounded.Notifications, stringResource(R.string.notifications_title),
                        trailing = rs.unread.takeIf { it > 0 }?.toString(), onClick = onNotifications)
                    // Новое слово добавляется кнопкой «+» на экране поиска
                    ActionRow(Icons.Rounded.TaskAlt, stringResource(R.string.tasks_title), onClick = onTasks)
                    ActionRow(Icons.Rounded.EmojiEvents, stringResource(R.string.rating_title), onClick = onRating)
                    ActionRow(Icons.AutoMirrored.Rounded.MenuBook, stringResource(R.string.guide_title), onClick = onGuide)
                    ActionRow(Icons.Rounded.History, stringResource(R.string.sent_title), onClick = onSent)
                    if (rs.role != Role.SUPERADMIN) {
                        ActionRow(Icons.Rounded.VerifiedUser,
                            stringResource(when { rs.request != null -> R.string.request_sent_row; else -> R.string.request_title }), onClick = onRoleRequest)
                    }
                }
            }

            // Удаление аккаунта по просьбе пользователя
            Text(
                stringResource(R.string.delete_account),
                style = MaterialTheme.typography.labelLarge,
                color = ErrorRed,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clip(CircleShape)
                    .clickable { askDelete = true }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }

    }

    when (editing) {
        EditField.Username -> TextEditDialog(
            title = stringResource(R.string.edit_username),
            initial = state.profile?.username.orEmpty(),
            keyboardType = KeyboardType.Text,
            onDismiss = { editing = null },
            onSave = { v -> vm.update { it.copy(username = v.trim().ifEmpty { null }) }; editing = null }
        )
        EditField.Phone -> TextEditDialog(
            title = stringResource(R.string.phone_label),
            initial = state.profile?.phone.orEmpty(),
            keyboardType = KeyboardType.Phone,
            onDismiss = { editing = null },
            onSave = { v -> vm.update { it.copy(phone = v.trim().ifEmpty { null }) }; editing = null }
        )
        EditField.Gender -> GenderDialog(
            current = state.profile?.gender,
            onDismiss = { editing = null },
            onSelect = { g -> vm.update { it.copy(gender = g) }; editing = null }
        )
        EditField.BirthDate -> BirthDateDialog(
            initial = state.profile?.birthDate,
            onDismiss = { editing = null },
            onSelect = { d -> vm.update { it.copy(birthDate = d) }; editing = null }
        )
        EditField.City -> TextEditDialog(
            title = stringResource(R.string.city_label),
            initial = state.profile?.city.orEmpty(),
            keyboardType = KeyboardType.Text,
            onDismiss = { editing = null },
            onSave = { v -> vm.update { it.copy(city = v.trim().take(80).ifEmpty { null }) }; editing = null }
        )
        EditField.Avatar -> AvatarPickerDialog(
            current = state.profile?.avatar,
            flag = state.profile?.flag,
            onDismiss = { editing = null },
            onSave = { code -> vm.update { it.copy(avatar = code) }; editing = null }
        )
        EditField.Country -> CountryPickerDialog(
            title = stringResource(R.string.country_label),
            current = state.profile?.country,
            onDismiss = { editing = null },
            // Флаг по умолчанию берётся из страны, если его ещё не выбрали
            onSelect = { c -> vm.update { it.copy(country = c, flag = it.flag ?: c) }; editing = null }
        )
        EditField.Flag -> CountryPickerDialog(
            title = stringResource(R.string.flag_label),
            current = state.profile?.flag,
            onDismiss = { editing = null },
            onSelect = { c -> vm.update { it.copy(flag = c) }; editing = null }
        )
        null -> Unit
    }

    if (showHelp) {
        AlertDialog(
            onDismissRequest = { showHelp = false },
            confirmButton = { TextButton({ showHelp = false }) { Text(stringResource(R.string.ok), color = Fr.colors.text) } },
            title = { Text(stringResource(R.string.help), color = Fr.colors.text) },
            text = { Text(stringResource(R.string.help_text), color = Fr.colors.text) }
        )
    }

    if (askDelete) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text(stringResource(R.string.delete_account_title), color = Fr.colors.text) },
            text = { Text(stringResource(R.string.delete_account_text), color = Fr.colors.text) },
            confirmButton = {
                TextButton({ askDelete = false; vm.deleteAccount(onClose) }) {
                    Text(stringResource(R.string.delete_account_confirm), color = ErrorRed, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = { TextButton({ askDelete = false }) { Text(stringResource(R.string.cancel), color = Fr.colors.text) } }
        )
    }

    if (state.deleteFailed) {
        AlertDialog(
            onDismissRequest = vm::dismissError,
            confirmButton = { TextButton(vm::dismissError) { Text(stringResource(R.string.ok), color = Fr.colors.text) } },
            text = { Text(stringResource(R.string.delete_account_failed), color = ErrorRed) }
        )
    }

    if (state.error) {
        AlertDialog(
            onDismissRequest = vm::dismissError,
            confirmButton = { TextButton(vm::dismissError) { Text(stringResource(R.string.ok), color = Fr.colors.text) } },
            text = { Text(stringResource(R.string.profile_save_failed), color = ErrorRed) }
        )
    }
}

// Быстрый просмотр фото: на весь экран, закрывается нажатием в любом месте
@Composable
private fun InfoRow(label: String, value: String?, onClick: (() -> Unit)?) {
    val colors = Fr.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.text)
        Spacer(Modifier.weight(1f))
        Text(value ?: stringResource(R.string.not_set), style = MaterialTheme.typography.bodyLarge, color = if (value == null) colors.label else colors.muted)
    }
}

@Composable
private fun ActionRow(icon: ImageVector, label: String, trailing: String? = null, onClick: () -> Unit) {
    val colors = Fr.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = colors.text, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = colors.text)
        Spacer(Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.bodyLarge, color = colors.muted)
    }
}

@Composable
private fun TextEditDialog(
    title: String,
    initial: String,
    keyboardType: KeyboardType,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = Fr.colors.text) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType)
            )
        },
        confirmButton = { TextButton({ onSave(value) }) { Text(stringResource(R.string.save), color = Fr.colors.text) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel), color = Fr.colors.text) } }
    )
}

@Composable
private fun GenderDialog(current: String?, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.gender_label), color = Fr.colors.text) },
        text = {
            Column {
                listOf("male" to R.string.gender_male, "female" to R.string.gender_female).forEach { (value, res) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(value) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = current == value, onClick = { onSelect(value) })
                        Text(stringResource(res), color = Fr.colors.text)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel), color = Fr.colors.text) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BirthDateDialog(initial: String?, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val initialMillis = initial?.let {
        runCatching { LocalDate.parse(it).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
    }
    val today = LocalDate.now()
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialMillis,
        yearRange = 1900..today.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) =
                !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isAfter(today)
            override fun isSelectableYear(year: Int) = year in 1900..today.year
        }
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton({
                pickerState.selectedDateMillis?.let { ms ->
                    onSelect(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().toString())
                } ?: onDismiss()
            }) { Text(stringResource(R.string.save), color = Fr.colors.text) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel), color = Fr.colors.text) } }
    ) {
        DatePicker(state = pickerState)
    }
}

// 2004-11-02 → 02.11.2004, как в макете
private fun formatDate(iso: String): String =
    runCatching { LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) }.getOrDefault(iso)
