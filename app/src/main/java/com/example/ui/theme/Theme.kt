package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val VozTvDarkColorScheme = darkColorScheme(
    primary = CyanPulse,
    onPrimary = MidnightInk,
    primaryContainer = GlassSurface,
    onPrimaryContainer = SkySoft,
    secondary = TealSpeaking,
    onSecondary = MidnightInk,
    secondaryContainer = ElevatedSurface,
    onSecondaryContainer = IceWhite,
    tertiary = AzureGlow,
    onTertiary = IceWhite,
    background = MidnightBg,
    onBackground = IceWhite,
    surface = DeepSurface,
    onSurface = IceWhite,
    surfaceVariant = ElevatedSurface,
    onSurfaceVariant = CoolSlate,
    surfaceContainerLowest = MidnightBg,
    surfaceContainerLow = DeepSurface,
    surfaceContainer = ElevatedSurface,
    surfaceContainerHigh = GlassSurface,
    outline = SurfaceBorder,
    outlineVariant = SurfaceBorder.copy(alpha = 0.6f),
    error = CoralAlert,
    onError = MidnightInk,
    errorContainer = CoralContainer,
    onErrorContainer = CoralAlert
)

val VozTvShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun VozTvTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = VozTvDarkColorScheme,
        typography = VozTvTypography,
        shapes = VozTvShapes,
        content = content
    )
}
