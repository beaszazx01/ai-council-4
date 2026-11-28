package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

private val CommandCenterDarkScheme = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = VoidBackground,
    primaryContainer = CyanContainer,
    onPrimaryContainer = TextPrimary,
    secondary = EmeraldAccent,
    onSecondary = VoidBackground,
    secondaryContainer = EmeraldContainer,
    onSecondaryContainer = TextPrimary,
    tertiary = AmberGold,
    onTertiary = VoidBackground,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = TextPrimary,
    background = VoidBackground,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceContainer,
    onSurfaceVariant = TextSecondary,
    surfaceContainer = SurfaceContainer,
    surfaceContainerHigh = SurfaceContainerHigh,
    outline = BorderSubtle,
    outlineVariant = BorderBright,
    error = ErrorCrimson,
    onError = TextPrimary,
    errorContainer = ErrorContainer,
    onErrorContainer = TextPrimary
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AiCouncilTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CommandCenterDarkScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
