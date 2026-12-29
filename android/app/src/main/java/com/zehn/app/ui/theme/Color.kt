package com.zehn.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// --- Dark OLED Tonal Palette ---
private val DarkBg = Color(0xFF0A0D14)
private val DarkSurfaceLowest = Color(0xFF06080D)
private val DarkSurfaceLow = Color(0xFF101520)
private val DarkSurface = Color(0xFF161D2B)
private val DarkSurfaceHigh = Color(0xFF1E2738)
private val DarkSurfaceHighest = Color(0xFF273248)

private val DarkTextPrimary = Color(0xFFF1F5F9)
private val DarkTextSecondary = Color(0xFF9AA8BE)
private val DarkOutline = Color(0xFF313E57)
private val DarkOutlineVariant = Color(0xFF1E283B)

private val DarkPrimary = Color(0xFF56C2F0)
private val DarkOnPrimary = Color(0xFF031926)
private val DarkPrimaryContainer = Color(0xFF12354A)
private val DarkOnPrimaryContainer = Color(0xFFC7ECFC)

private val DarkSecondary = Color(0xFF4AD6A1)
private val DarkOnSecondary = Color(0xFF042217)
private val DarkSecondaryContainer = Color(0xFF103329)
private val DarkOnSecondaryContainer = Color(0xFFB8F3DB)

private val DarkTertiary = Color(0xFFB197FC)
private val DarkOnTertiary = Color(0xFF1E1142)
private val DarkTertiaryContainer = Color(0xFF261E42)
private val DarkOnTertiaryContainer = Color(0xFFE5DBFF)

private val DarkError = Color(0xFFF87171)
private val DarkOnError = Color(0xFF2D070A)
private val DarkErrorContainer = Color(0xFF3D151B)
private val DarkOnErrorContainer = Color(0xFFFECACA)

// --- Light Gallery Tonal Palette ---
private val LightBg = Color(0xFFF7F8FA)
private val LightSurfaceLowest = Color(0xFFFFFFFF)
private val LightSurfaceLow = Color(0xFFF1F3F7)
private val LightSurface = Color(0xFFE9EDF3)
private val LightSurfaceHigh = Color(0xFFE1E6EE)
private val LightSurfaceHighest = Color(0xFFD7DEE8)

private val LightTextPrimary = Color(0xFF0F172A)
private val LightTextSecondary = Color(0xFF475569)
private val LightOutline = Color(0xFFCBD5E1)
private val LightOutlineVariant = Color(0xFFE2E8F0)

private val LightPrimary = Color(0xFF0277B5)
private val LightOnPrimary = Color(0xFFFFFFFF)
private val LightPrimaryContainer = Color(0xFFD6F0FC)
private val LightOnPrimaryContainer = Color(0xFF042B42)

private val LightSecondary = Color(0xFF0E8A5F)
private val LightOnSecondary = Color(0xFFFFFFFF)
private val LightSecondaryContainer = Color(0xFFD1F5E6)
private val LightOnSecondaryContainer = Color(0xFF042E1F)

private val LightTertiary = Color(0xFF6D4AC7)
private val LightOnTertiary = Color(0xFFFFFFFF)
private val LightTertiaryContainer = Color(0xFFEAE2FF)
private val LightOnTertiaryContainer = Color(0xFF241054)

private val LightError = Color(0xFFDC2626)
private val LightOnError = Color(0xFFFFFFFF)
private val LightErrorContainer = Color(0xFFFEE2E2)
private val LightOnErrorContainer = Color(0xFF450A0A)

val ZehnDarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    background = DarkBg,
    onBackground = DarkTextPrimary,
    surface = DarkBg,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceHigh,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = DarkSurfaceLowest,
    surfaceContainerLow = DarkSurfaceLow,
    surfaceContainer = DarkSurface,
    surfaceContainerHigh = DarkSurfaceHigh,
    surfaceContainerHighest = DarkSurfaceHighest,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
)

val ZehnLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    background = LightBg,
    onBackground = LightTextPrimary,
    surface = LightBg,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceHigh,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLowest = LightSurfaceLowest,
    surfaceContainerLow = LightSurfaceLow,
    surfaceContainer = LightSurface,
    surfaceContainerHigh = LightSurfaceHigh,
    surfaceContainerHighest = LightSurfaceHighest,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
)

@Immutable
data class ZehnSemanticColors(
    val voiceAccent: Color,
    val onVoiceAccent: Color,
    val voiceContainer: Color,
    val truthAccent: Color,
    val truthContainer: Color,
    val warningAccent: Color,
    val warningContainer: Color,
    val errorAccent: Color,
    val errorContainer: Color,
    val mutedText: Color,
    val categoryPeople: Color,
    val categoryPlaces: Color,
    val categoryProjects: Color,
    val categoryEvents: Color,
    val categoryOther: Color,
)

val DarkZehnSemanticColors = ZehnSemanticColors(
    voiceAccent = Color(0xFFEF4444),
    onVoiceAccent = Color(0xFFFFFFFF),
    voiceContainer = Color(0xFF2B1419),
    truthAccent = DarkSecondary,
    truthContainer = DarkSecondaryContainer,
    warningAccent = Color(0xFFF5B73B),
    warningContainer = Color(0xFF2C2311),
    errorAccent = DarkError,
    errorContainer = DarkErrorContainer,
    mutedText = Color(0xFF6B7B94),
    categoryPeople = DarkPrimary,
    categoryPlaces = DarkTertiary,
    categoryProjects = DarkSecondary,
    categoryEvents = Color(0xFFF5B73B),
    categoryOther = DarkTextSecondary,
)

val LightZehnSemanticColors = ZehnSemanticColors(
    voiceAccent = Color(0xFFDC2626),
    onVoiceAccent = Color(0xFFFFFFFF),
    voiceContainer = Color(0xFFFEE2E2),
    truthAccent = LightSecondary,
    truthContainer = LightSecondaryContainer,
    warningAccent = Color(0xFFB45309),
    warningContainer = Color(0xFFFEF3C7),
    errorAccent = LightError,
    errorContainer = LightErrorContainer,
    mutedText = Color(0xFF64748B),
    categoryPeople = LightPrimary,
    categoryPlaces = LightTertiary,
    categoryProjects = LightSecondary,
    categoryEvents = Color(0xFFD97706),
    categoryOther = LightTextSecondary,
)

val LocalZehnSemanticColors = staticCompositionLocalOf { DarkZehnSemanticColors }

/**
 * Legacy token bridge kept while remaining Phase A screens migrate to
 * MaterialTheme.colorScheme and ZehnTheme.semantic.
 */
object ZehnColors {
    val Background = DarkBg
    val Surface = DarkSurfaceLow
    val SurfaceElevated = DarkSurface
    val Border = DarkOutlineVariant
    val TextPrimary = DarkTextPrimary
    val TextSecondary = DarkTextSecondary
    val TextMuted = Color(0xFF6B7B94)

    val AccentSky = DarkPrimary
    val AccentEmerald = DarkSecondary
    val AccentViolet = DarkTertiary
    val AccentAmber = Color(0xFFF5B73B)
    val AccentCoral = DarkError
    val RecordRed = Color(0xFFEF4444)
}
