package com.vibecodear.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object VcColors {
    val Primary = Color(0xFF8B5CF6)
    val Secondary = Color(0xFFA78BFA)
    val Accent = Color(0xFFC4B5FD)
    val Background = Color(0xFF101014)
    val Surface = Color(0xFF1A1A22)
    val SurfaceHigh = Color(0xFF24242E)
    val Outline = Color(0xFF34343F)
    val Success = Color(0xFF34D399)
    val Warning = Color(0xFFFBBF24)
    val Danger = Color(0xFFF87171)
    /** Neutral tone for "not started" states; readable on both themes. */
    val Muted = Color(0xFF9CA3AF)
}

private val DarkScheme = darkColorScheme(
    primary = VcColors.Primary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3B2A6B),
    onPrimaryContainer = VcColors.Accent,
    secondary = VcColors.Secondary,
    onSecondary = Color(0xFF1B1033),
    tertiary = VcColors.Accent,
    background = VcColors.Background,
    onBackground = Color(0xFFE7E5EE),
    surface = VcColors.Background,
    onSurface = Color(0xFFE7E5EE),
    surfaceVariant = VcColors.Surface,
    onSurfaceVariant = Color(0xFFA9A6B8),
    surfaceContainerLowest = VcColors.Background,
    surfaceContainerLow = VcColors.Surface,
    surfaceContainer = VcColors.Surface,
    surfaceContainerHigh = VcColors.SurfaceHigh,
    surfaceContainerHighest = VcColors.SurfaceHigh,
    outline = VcColors.Outline,
    outlineVariant = VcColors.Outline,
    error = VcColors.Danger,
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF6D3FE0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE7FE),
    onPrimaryContainer = Color(0xFF2C1A63),
    secondary = Color(0xFF7C5CD6),
    tertiary = Color(0xFF8B5CF6),
    background = Color(0xFFF8F7FB),
    surface = Color(0xFFF8F7FB),
    surfaceVariant = Color(0xFFEFEDF5),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF2F0F8),
)

private val VcTypography = Typography().run {
    copy(
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
    )
}

private val VcShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
)

enum class ThemeMode { DARK, LIGHT, SYSTEM }

@Composable
fun VibecodearTheme(mode: ThemeMode = ThemeMode.DARK, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) DarkScheme else LightScheme,
        typography = VcTypography,
        shapes = VcShapes,
        content = content,
    )
}
