package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val GamingVaultDarkColorScheme = darkColorScheme(
    primary = DarkAccent,
    onPrimary = DarkAccentOn,
    primaryContainer = DarkAccentTint,
    onPrimaryContainer = DarkAccent,
    secondary = DarkTextPrimary,
    onSecondary = DarkCanvas,
    secondaryContainer = DarkSurfaceHigh,
    onSecondaryContainer = DarkTextPrimary,
    tertiary = DarkAmber,
    onTertiary = DarkCanvas,
    tertiaryContainer = DarkAmberTint,
    onTertiaryContainer = DarkAmber,
    error = DarkError,
    onError = DarkCanvas,
    background = DarkCanvas,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = DarkCanvas,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceElevated,
    surfaceContainerHigh = DarkSurfaceHigh,
    surfaceContainerHighest = DarkHairline,
    outline = DarkHairline,
    outlineVariant = DarkHairline.copy(alpha = 0.6f),
)

private val GamingVaultLightColorScheme = lightColorScheme(
    primary = LightAccent,
    onPrimary = LightAccentOn,
    primaryContainer = LightAccentTint,
    onPrimaryContainer = LightAccent,
    secondary = LightTextPrimary,
    onSecondary = LightCanvas,
    secondaryContainer = LightSurfaceElevated,
    onSecondaryContainer = LightTextPrimary,
    tertiary = LightAmber,
    onTertiary = LightCanvas,
    tertiaryContainer = LightAmberTint,
    onTertiaryContainer = LightAmber,
    background = LightCanvas,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceElevated,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLowest = LightCanvas,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurface,
    surfaceContainerHigh = LightSurfaceElevated,
    surfaceContainerHighest = LightHairline,
    outline = LightHairline,
    outlineVariant = LightHairline.copy(alpha = 0.7f),
)

val GamingVaultShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

@Composable
fun GamingVaultTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) GamingVaultDarkColorScheme else GamingVaultLightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = GamingVaultTypography,
        shapes = GamingVaultShapes,
        content = content,
    )
}
