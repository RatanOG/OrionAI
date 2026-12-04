package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val OrionDarkColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = StarWhite,
    primaryContainer = ElectricBlueContainer,
    onPrimaryContainer = ElectricBlueBright,
    secondary = ElectricBlueBright,
    onSecondary = ObsidianVoid,
    secondaryContainer = ObsidianSurfaceHighest,
    onSecondaryContainer = StarWhite,
    tertiary = ElectricCyan,
    onTertiary = ObsidianVoid,
    tertiaryContainer = ObsidianSurfaceHigh,
    onTertiaryContainer = ElectricCyan,
    background = ObsidianVoid,
    onBackground = StarWhite,
    surface = ObsidianSurface,
    onSurface = StarWhite,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = StarSilver,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = ObsidianOutline,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineSubtle,
    error = SignalCrimsonDark,
    onError = ObsidianVoid,
)

private val OrionLightColorScheme = lightColorScheme(
    primary = ElectricBlueDeep,
    onPrimary = PolarSurface,
    primaryContainer = PolarSurfaceHigh,
    onPrimaryContainer = ElectricBlueDeep,
    secondary = ElectricBlue,
    onSecondary = PolarSurface,
    secondaryContainer = PolarSurfaceContainer,
    onSecondaryContainer = InkBlack,
    tertiary = ElectricBlueDeep,
    onTertiary = PolarSurface,
    tertiaryContainer = PolarSurfaceHigh,
    onTertiaryContainer = InkBlack,
    background = PolarWhite,
    onBackground = InkBlack,
    surface = PolarSurface,
    onSurface = InkBlack,
    surfaceVariant = PolarSurfaceContainer,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = PolarSurface,
    surfaceContainerLow = PolarWhite,
    surfaceContainer = PolarSurfaceContainer,
    surfaceContainerHigh = PolarSurfaceHigh,
    surfaceContainerHighest = PolarOutline,
    outline = PolarOutline,
    outlineVariant = PolarSurfaceHigh,
    error = SignalCrimson,
    onError = PolarSurface,
)

val OrionShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun OrionTheme(
    themeMode: String = "DARK",
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode.uppercase()) {
        "LIGHT" -> false
        "DARK" -> true
        else -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) OrionDarkColorScheme else OrionLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = OrionTypography,
        shapes = OrionShapes,
        content = content
    )
}
