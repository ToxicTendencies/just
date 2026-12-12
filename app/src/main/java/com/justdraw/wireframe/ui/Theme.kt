package com.justdraw.wireframe.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Colors = lightColorScheme(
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

@Composable
fun JustDrawTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Typography(), content = content)
}
