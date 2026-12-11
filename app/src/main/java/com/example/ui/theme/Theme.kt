package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val ArianaLightColorScheme = lightColorScheme(
    primary = ArianaColors.PrimaryBlue,
    onPrimary = ArianaColors.TextOnPrimary,
    primaryContainer = ArianaColors.PrimaryBlueSoft,
    onPrimaryContainer = ArianaColors.PrimaryDarkBlue,
    secondary = ArianaColors.PrimaryDarkBlue,
    secondaryContainer = ArianaColors.PrimaryBlueSoft,
    onSecondaryContainer = ArianaColors.PrimaryBlue,
    surfaceContainer = ArianaColors.SurfaceMuted,
    surfaceContainerLow = ArianaColors.SurfaceSubtle,
    surfaceContainerHigh = ArianaColors.Surface,
    onSecondary = ArianaColors.TextOnPrimary,
    background = ArianaColors.Background,
    onBackground = ArianaColors.TextPrimary,
    surface = ArianaColors.Surface,
    onSurface = ArianaColors.TextPrimary,
    surfaceVariant = ArianaColors.SurfaceMuted,
    onSurfaceVariant = ArianaColors.TextSecondary,
    outline = ArianaColors.Border,
    error = ArianaColors.Error,
    onError = ArianaColors.TextOnPrimary
)

private val ArianaShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun ArianaTheme(
    layoutDirection: LayoutDirection = LayoutDirection.Rtl,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        MaterialTheme(
            colorScheme = ArianaLightColorScheme,
            typography = ArianaMaterialTypography,
            shapes = ArianaShapes,
            content = content
        )
    }
}
