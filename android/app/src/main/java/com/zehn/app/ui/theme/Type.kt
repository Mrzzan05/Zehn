package com.zehn.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp
import com.zehn.app.R

val VazirmatnFontFamily = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

/**
 * Persian-tuned Material 3 Typography scale using Vazirmatn.
 * Headlines use ~1.3x line-height; body styles use 1.55x-1.65x line-height
 * so Persian dots and diacritics never crowd vertically, while TextDirection.Content
 * renders both Persian (RTL) and English (LTR) observations cleanly.
 */
val ZehnTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontSize = 28.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 36.sp,
        textDirection = TextDirection.Content,
    ),
    headlineMedium = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontSize = 24.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 32.sp,
        textDirection = TextDirection.Content,
    ),
    headlineSmall = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 28.sp,
        textDirection = TextDirection.Content,
    ),
    titleLarge = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 26.sp,
        textDirection = TextDirection.Content,
    ),
    titleMedium = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 24.sp,
        textDirection = TextDirection.Content,
    ),
    titleSmall = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 22.sp,
        textDirection = TextDirection.Content,
    ),
    bodyLarge = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontSize = 15.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 24.sp, // 1.60x for Persian legibility
        textDirection = TextDirection.Content,
    ),
    bodyMedium = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 22.sp, // 1.57x
        textDirection = TextDirection.Content,
    ),
    bodySmall = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 19.sp, // 1.58x
        textDirection = TextDirection.Content,
    ),
    labelLarge = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 20.sp,
        textDirection = TextDirection.Content,
    ),
    labelMedium = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 18.sp,
        textDirection = TextDirection.Content,
    ),
    labelSmall = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 16.sp,
        textDirection = TextDirection.Content,
    ),
)

private val PERSIAN_DIGITS = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')

/**
 * Formats user-facing UI counts and localized timestamps in Persian digits (۰-۹).
 * Keep technical IDs (#14), model names (gemma3:4b), URLs, and code in Latin digits.
 */
fun String.toPersianDigits(): String = buildString(length) {
    for (ch in this@toPersianDigits) {
        if (ch in '0'..'9') {
            append(PERSIAN_DIGITS[ch - '0'])
        } else {
            append(ch)
        }
    }
}

fun Int.toPersianDigits(): String = toString().toPersianDigits()
