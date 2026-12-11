package com.viralstudio.ai.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.viralstudio.ai.R

/**
 * Identidad visual de viralstudio. — monocromática.
 * El color de la interfaz lo ponen las miniaturas reales de los videos; rojo, ámbar y verde se
 * reservan para errores, avisos y estados funcionales.
 */
object Vs {
    val Bg = Color(0xFF0C0C0C)
    val Surface = Color(0xFF191919)
    val Line = Color(0xFF292929)
    val Muted = Color(0xFFB3B3B3)
    val Fg = Color(0xFFFFFFFF)
    val OnFg = Color(0xFF0C0C0C)
    /** Texto deshabilitado (contraste 4,6:1 sobre #191919). */
    val Disabled = Color(0xFF7A7A7A)

    // Sólo para estados funcionales.
    val Error = Color(0xFFE5484D)
    val Warning = Color(0xFFF2B43C)
    val Success = Color(0xFF46B06A)
    val ErrorSurface = Color(0xFF241416)
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private val Mono = darkColorScheme(
    primary = Vs.Fg, onPrimary = Vs.OnFg,
    primaryContainer = Vs.Surface, onPrimaryContainer = Vs.Fg,
    inversePrimary = Vs.OnFg,
    secondary = Vs.Fg, onSecondary = Vs.OnFg,
    secondaryContainer = Vs.Line, onSecondaryContainer = Vs.Fg,
    tertiary = Vs.Fg, onTertiary = Vs.OnFg,
    tertiaryContainer = Vs.Line, onTertiaryContainer = Vs.Fg,
    background = Vs.Bg, onBackground = Vs.Fg,
    surface = Vs.Bg, onSurface = Vs.Fg,
    surfaceVariant = Vs.Surface, onSurfaceVariant = Vs.Muted,
    surfaceTint = Color.Transparent,
    surfaceBright = Vs.Line, surfaceDim = Vs.Bg,
    surfaceContainerLowest = Vs.Bg, surfaceContainerLow = Vs.Surface,
    surfaceContainer = Vs.Surface, surfaceContainerHigh = Vs.Surface, surfaceContainerHighest = Vs.Line,
    inverseSurface = Vs.Fg, inverseOnSurface = Vs.OnFg,
    error = Vs.Error, onError = Vs.Fg,
    errorContainer = Vs.ErrorSurface, onErrorContainer = Color(0xFFFFC7C9),
    outline = Vs.Line, outlineVariant = Vs.Line,
    scrim = Color.Black,
)

private fun inter(size: Int, weight: FontWeight, line: Int, tracking: Double = 0.0) =
    TextStyle(fontFamily = Inter, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp, letterSpacing = tracking.em)

private val VsType = Typography(
    displayLarge = inter(44, FontWeight.SemiBold, 50, -0.03),
    displayMedium = inter(36, FontWeight.SemiBold, 42, -0.03),
    displaySmall = inter(30, FontWeight.SemiBold, 36, -0.025),
    headlineLarge = inter(28, FontWeight.SemiBold, 34, -0.02),
    headlineMedium = inter(24, FontWeight.SemiBold, 30, -0.02),
    headlineSmall = inter(21, FontWeight.SemiBold, 28, -0.015),
    titleLarge = inter(19, FontWeight.SemiBold, 26, -0.01),
    titleMedium = inter(16, FontWeight.SemiBold, 22, -0.005),
    titleSmall = inter(14, FontWeight.Medium, 20),
    bodyLarge = inter(16, FontWeight.Normal, 24),
    bodyMedium = inter(14, FontWeight.Normal, 21),
    bodySmall = inter(13, FontWeight.Normal, 19),
    labelLarge = inter(14, FontWeight.Medium, 20),
    labelMedium = inter(12, FontWeight.Medium, 16),
    labelSmall = inter(11, FontWeight.Medium, 14, 0.06),
)

private val VsShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

@Composable
fun ViralStudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Mono, typography = VsType, shapes = VsShapes, content = content)
}
