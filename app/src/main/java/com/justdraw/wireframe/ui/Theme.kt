package com.justdraw.wireframe.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF4F46E5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = Color(0xFF5B6472),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6E8EC),
    onSecondaryContainer = Color(0xFF2A2F37),
    background = Color(0xFFF5F6F8),
    onBackground = Color(0xFF1B1E24),
    surface = Color.White,
    onSurface = Color(0xFF1B1E24),
    surfaceVariant = Color(0xFFEDEFF2),
    onSurfaceVariant = Color(0xFF5B6472),
    outline = Color(0xFFC7CBD2),
    outlineVariant = Color(0xFFE2E5E9),
    error = Color(0xFFD64545)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9BA3FF),
    onPrimary = Color(0xFF14154A),
    primaryContainer = Color(0xFF2B2F63),
    onPrimaryContainer = Color(0xFFE2E4FF),
    secondary = Color(0xFFB6BDCB),
    onSecondary = Color(0xFF1B1F26),
    secondaryContainer = Color(0xFF262A32),
    onSecondaryContainer = Color(0xFFDFE3EA),
    background = Color(0xFF101115),
    onBackground = Color(0xFFE6E8EE),
    surface = Color(0xFF1A1C22),
    onSurface = Color(0xFFE6E8EE),
    surfaceVariant = Color(0xFF23262D),
    onSurfaceVariant = Color(0xFFAAB1BD),
    outline = Color(0xFF3B404A),
    outlineVariant = Color(0xFF2B2F37),
    error = Color(0xFFFF6B6B)
)

@Composable
fun JustDrawTheme(darkTheme: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography(),
        content = content
    )
}
