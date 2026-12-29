package com.zehn.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp

object ZehnColors {
    val Background = Color(0xFF0B0F17)
    val Surface = Color(0xFF121824)
    val SurfaceElevated = Color(0xFF1A2333)
    val Border = Color(0xFF263248)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)

    val AccentSky = Color(0xFF38BDF8)
    val AccentEmerald = Color(0xFF34D399)
    val AccentViolet = Color(0xFFA78BFA)
    val AccentAmber = Color(0xFFFBBF24)
    val AccentCoral = Color(0xFFFB7185)
    val RecordRed = Color(0xFFEF4444)
}

private val ZehnDarkScheme = darkColorScheme(
    primary = ZehnColors.AccentSky,
    onPrimary = Color(0xFF031522),
    secondary = ZehnColors.AccentEmerald,
    onSecondary = Color(0xFF042016),
    tertiary = ZehnColors.AccentViolet,
    onTertiary = Color(0xFF1A1033),
    background = ZehnColors.Background,
    onBackground = ZehnColors.TextPrimary,
    surface = ZehnColors.Surface,
    onSurface = ZehnColors.TextPrimary,
    surfaceVariant = ZehnColors.SurfaceElevated,
    onSurfaceVariant = ZehnColors.TextSecondary,
    outline = ZehnColors.Border,
    error = ZehnColors.AccentCoral,
    onError = Color(0xFF29060E),
)

/**
 * Every body/title style uses TextDirection.Content so Persian (RTL) and
 * English (LTR) observations render natively without manual alignment hacks.
 */
private val ZehnTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 28.sp,
        textDirection = TextDirection.Content,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 22.sp,
        textDirection = TextDirection.Content,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 20.sp,
        textDirection = TextDirection.Content,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 22.sp,
        textDirection = TextDirection.Content,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 20.sp,
        textDirection = TextDirection.Content,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 16.sp,
        textDirection = TextDirection.Content,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 16.sp,
        textDirection = TextDirection.Content,
    ),
)

@Composable
fun ZehnTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ZehnDarkScheme,
        typography = ZehnTypography,
        content = content,
    )
}
