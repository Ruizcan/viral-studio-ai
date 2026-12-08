package com.viralstudio.ai.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SpaceColors = darkColorScheme(
    primary = Color(0xFF6BD8FF),
    onPrimary = Color(0xFF00222E),
    primaryContainer = Color(0xFF00465C),
    onPrimaryContainer = Color(0xFFBDEBFF),
    secondary = Color(0xFFFFC46B),
    onSecondary = Color(0xFF2E1B00),
    tertiary = Color(0xFFB18CFF),
    background = Color(0xFF05070F),
    onBackground = Color(0xFFE3E6F0),
    surface = Color(0xFF0B0F1C),
    onSurface = Color(0xFFE3E6F0),
    surfaceVariant = Color(0xFF171C2E),
    onSurfaceVariant = Color(0xFFB4BAD0),
    surfaceContainer = Color(0xFF10152A),
    surfaceContainerHigh = Color(0xFF161C34),
    error = Color(0xFFFF6B7A),
    outline = Color(0xFF3A4260),
)

@Composable
fun ViralStudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = SpaceColors, content = content)
}
