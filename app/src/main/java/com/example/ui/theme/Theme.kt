package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = BdsNavyLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF10345B),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = BdsExcelGreenBright,
    onSecondary = Color(0xFF003822),
    secondaryContainer = Color(0xFF064E3B),
    onSecondaryContainer = Color(0xFFD1FAE5),
    tertiary = AmberWarning,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutline,
    error = CoralError,
    onError = Color.White,
    errorContainer = Color(0xFF450A0A),
    onErrorContainer = Color(0xFFFECACA)
)

private val LightColorScheme = lightColorScheme(
    primary = BdsNavy,
    onPrimary = Color.White,
    primaryContainer = BdsIceBlueBg,
    onPrimaryContainer = BdsNavy,
    secondary = BdsExcelGreen,
    onSecondary = Color.White,
    secondaryContainer = BdsGreenBgLight,
    onSecondaryContainer = BdsExcelGreen,
    tertiary = AmberWarning,
    background = BdsCanvasBg,
    onBackground = BdsTextPrimary,
    surface = BdsCardSurface,
    onSurface = BdsTextPrimary,
    surfaceVariant = BdsSurfaceMuted,
    onSurfaceVariant = BdsTextSecondary,
    outline = BdsBorderStrong,
    outlineVariant = BdsBorderSubtle,
    error = CoralError,
    onError = Color.White,
    errorContainer = CoralErrorBg,
    onErrorContainer = Color(0xFF7F1D1D)
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(18.dp)
)

@Composable
fun BdsInfoChipTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = AppShapes,
        content = content
    )
}
