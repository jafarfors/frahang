package com.example.mypersiandictyak.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mypersiandictyak.R
import com.example.mypersiandictyak.ui.theme.Fr
import com.example.mypersiandictyak.ui.theme.GlassCard
import com.example.mypersiandictyak.ui.theme.aurora

// Отступы экранов авторизации (макет: поля 912 px при ширине 1080 → 28 dp по бокам)
object AuthDimens {
    val SidePadding = 28.dp
    val FieldHeight = 54.dp
    val FieldGap = 14.dp
    val CardCorner = 28.dp
}

// Каркас экранов входа: фон темы, кнопки сверху, содержимое в стеклянной карточке, основная кнопка снизу
@Composable
fun AuthScaffold(
    onBack: (() -> Unit)?,
    onClose: (() -> Unit)?,
    bottom: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Fr.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .aurora(colors)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        HeaderActions(onBack = onBack, onClose = onClose)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DictDimens.Side)
        ) {
            GlassCard(Modifier.fillMaxWidth(), corner = AuthDimens.CardCorner, contentPadding = 20.dp) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, content = content)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DictDimens.Side)
                .padding(top = 12.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = bottom
        )
    }
}

// Стрелка "назад" слева и крестик справа (88 px → 29 dp, отступ 48 px → 16 dp)
@Composable
fun HeaderActions(
    onBack: (() -> Unit)?,
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier,
    tint: androidx.compose.ui.graphics.Color = Fr.colors.text,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBackIos,
                    contentDescription = stringResource(R.string.back),
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }
        } else Spacer(Modifier.size(48.dp))
        if (onClose != null) {
            IconButton(onClick = onClose) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.close),
                    tint = tint,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}

@Composable
fun AuthTitle(title: String, subtitle: String? = null) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineMedium,
        color = Fr.colors.text,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
    if (subtitle != null) {
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = Fr.colors.text,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// Поле-"таблетка": голубая заливка, тонкая обводка, иконка слева
@Composable
fun PillTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {},
    isError: Boolean = false,
    textAlign: TextAlign = TextAlign.Start,
) {
    var visible by remember { mutableStateOf(false) }
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = Fr.colors.text, textAlign = textAlign)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = textStyle,
        cursorBrush = SolidColor(Fr.colors.text),
        visualTransformation = if (isPassword && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (isPassword) KeyboardType.Password else keyboardType,
            imeAction = imeAction,
            autoCorrectEnabled = false
        ),
        // Для Next оставляем стандартное поведение — переход к следующему полю
        keyboardActions = if (imeAction == ImeAction.Next) KeyboardActions.Default
        else KeyboardActions(onAny = { onImeAction() }),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(AuthDimens.FieldHeight)
                    .clip(CircleShape)
                    .background(Fr.colors.glass)
                    .border(1.dp, if (isError) MaterialTheme.colorScheme.error else Fr.colors.glassBorder, CircleShape)
                    .padding(start = 22.dp, end = if (isPassword) 8.dp else 22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (leadingIcon != null) {
                    Icon(leadingIcon, contentDescription = null, tint = Fr.colors.text, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(16.dp))
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            placeholder,
                            style = textStyle.copy(color = Fr.colors.label),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    inner()
                }
                if (isPassword) {
                    IconButton(onClick = { visible = !visible }) {
                        Icon(
                            if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = stringResource(if (visible) R.string.hide_password else R.string.show_password),
                            tint = Fr.colors.text,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    )
}

// Тёмная кнопка во всю ширину (912×176 px → 58 dp)
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(AuthDimens.FieldHeight)
            .clip(CircleShape)
            .background(if (enabled) Fr.colors.selected else Fr.colors.selected.copy(alpha = 0.5f))
            .clickable(enabled = enabled && !loading, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            CircularProgressIndicator(color = Fr.colors.onSelected, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
        } else {
            Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp), color = Fr.colors.onSelected)
        }
    }
}

// Вторая кнопка рядом с основной: стеклянная
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Fr.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(AuthDimens.FieldHeight)
            .clip(CircleShape)
            .background(colors.chip)
            .border(1.dp, colors.chipBorder, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp), color = colors.text)
    }
}

// Круглая галочка "remember me" / "I agree"
@Composable
fun RoundCheck(checked: Boolean, onCheckedChange: (Boolean) -> Unit, label: @Composable () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (checked) Fr.colors.selected else Fr.colors.chip)
                .border(1.5.dp, if (checked) Fr.colors.selected else Fr.colors.chipBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (checked) Icon(Icons.Rounded.Check, null, tint = Fr.colors.onSelected, modifier = Modifier.size(12.dp))
        }
        Spacer(Modifier.width(12.dp))
        label()
    }
}

@Composable
fun FormMessage(errorRes: Int?, infoRes: Int? = null) {
    val res = errorRes ?: infoRes ?: return
    Text(
        text = stringResource(res),
        color = if (errorRes != null) MaterialTheme.colorScheme.error else Fr.colors.muted,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
    )
}

@Composable
fun TextLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, underline: Boolean = true) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium.copy(
            fontWeight = FontWeight.Medium,
            textDecoration = if (underline) androidx.compose.ui.text.style.TextDecoration.Underline else null
        ),
        color = Fr.colors.text,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(4.dp)
    )
}

// Стандартный шаблон Android пропускает "name@gmail.m" — дополнительно требуем домен
// верхнего уровня хотя бы из двух букв
fun isValidEmail(email: String): Boolean {
    val e = email.trim()
    return android.util.Patterns.EMAIL_ADDRESS.matcher(e).matches() &&
        Regex("""\.[A-Za-z]{2,}$""").containsMatchIn(e)
}
