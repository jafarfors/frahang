package com.example.mypersiandictyak.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.mypersiandictyak.R

// Inter: интерфейс, латиница автора и таджикская кириллица (все буквы проверены). Vazirmatn: арабица
val Inter = FontFamily(
    Font(R.font.inter_400, FontWeight.Normal),
    Font(R.font.inter_500, FontWeight.Medium),
    Font(R.font.inter_600, FontWeight.SemiBold),
    Font(R.font.inter_700, FontWeight.Bold),
)
val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_400, FontWeight.Normal),
    Font(R.font.vazirmatn_600, FontWeight.SemiBold),
)
// Примеры. В Literata нет таджикских ӣ ӯ ҷ ҳ, в PT Serif есть
val PtSerif = FontFamily(
    Font(R.font.ptserif_400, FontWeight.Normal),
    Font(R.font.ptserif_400_italic, FontWeight.Normal, FontStyle.Italic),
)

// Размеры: макет 1080×2340 px = 360×780 dp (×3)
val AppTypography = typographyWith(Inter)

// Интерфейс на персидском: тот же набор размеров, но шрифтом Vazirmatn
fun typographyWith(ui: FontFamily) = Typography(
    // "Welcome back", "Register", "Durud! Hello!"
    headlineMedium = TextStyle(fontFamily = ui, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
    // "Enter the code sent your E-mail"
    headlineSmall = TextStyle(fontFamily = ui, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 26.sp),
    // Слово в карточке
    titleLarge = TextStyle(fontFamily = ui, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    // "SIGN IN" на кнопках
    titleMedium = TextStyle(fontFamily = ui, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = 0.5.sp),
    // Заголовки секций "Synonyms:"
    titleSmall = TextStyle(fontFamily = ui, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = ui, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = ui, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = ui, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = ui, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = ui, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
)
