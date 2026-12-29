package com.zehn.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

object ZehnTheme {
    val semantic: ZehnSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalZehnSemanticColors.current
}

@Composable
fun ZehnTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) ZehnDarkColorScheme else ZehnLightColorScheme
    val semanticColors = if (darkTheme) DarkZehnSemanticColors else LightZehnSemanticColors

    CompositionLocalProvider(LocalZehnSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ZehnTypography,
            shapes = ZehnShapes,
            content = content,
        )
    }
}
