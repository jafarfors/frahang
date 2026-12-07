package com.example.mypersiandictyak.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Цвета сняты с макета Figma (StatisTikos)

// Основные
val DarkTeal = Color(0xFF06303A)        // кнопки, шапка, нижнее меню, заголовки
val MediumTeal = Color(0xFF0B7C86)      // верх градиента, переводы в списке
val AquaLight = Color(0xFFB6F6FF)       // текст и иконки на тёмном фоне
val AquaBorder = Color(0xFF7FEFFF)      // тонкая обводка полей ввода
val AquaFill = Color(0xFFEEFCFF)        // заливка полей ввода
val White = Color(0xFFFFFFFF)
val HintGrey = Color(0xFF8A9A9C)        // плейсхолдеры, "remember me"

// Экраны словаря
val Cream = Color(0xFFF6F2E9)           // фон экранов словаря
val ListItemBg = Color(0xFFECEAE2)      // фон строки в результатах поиска
val WordHeaderBg = Color(0xFFDDDFD8)    // шапка карточки слова
val SectionBg = Color(0xFFE9E9E1)       // блоки "Synonyms" / "Examples"
val PersianGreen = Color(0xFF33C10D)    // персидские слова
val ForeignRed = Color(0xFF7A0A0A)      // неперсидские синонимы, перевод примера
val DividerGrey = Color(0xFF9AA5A5)
val ErrorRed = Color(0xFFC62828)

val AuthGradient = Brush.verticalGradient(listOf(MediumTeal, DarkTeal))
