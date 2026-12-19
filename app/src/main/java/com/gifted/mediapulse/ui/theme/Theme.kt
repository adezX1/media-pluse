package com.gifted.mediapulse.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StudioDarkColorScheme = darkColorScheme(
    primary = ElectricMint,
    onPrimary = OnElectricMint,
    primaryContainer = MintContainer,
    onPrimaryContainer = OnMintContainer,
    secondary = WarmAmber,
    onSecondary = OnWarmAmber,
    secondaryContainer = AmberContainer,
    onSecondaryContainer = OnAmberContainer,
    tertiary = StudioViolet,
    onTertiary = OnStudioViolet,
    tertiaryContainer = VioletContainer,
    onTertiaryContainer = OnVioletContainer,
    background = ObsidianBg,
    onBackground = CrispWhite,
    surface = GraphiteSurface,
    onSurface = CrispWhite,
    surfaceVariant = CarbonSurfaceVariant,
    onSurfaceVariant = MutedSlate,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = GraphiteSurface,
    surfaceContainer = CarbonSurfaceVariant,
    surfaceContainerHigh = ElevatedSlate,
    surfaceContainerHighest = HighestSlate,
    outline = SubtleBorder,
    outlineVariant = CarbonSurfaceVariant,
    error = CoralError,
    onError = OnCoralError,
)

private val StudioLightColorScheme = lightColorScheme(
    primary = DeepEmerald,
    onPrimary = StudioLightSurface,
    primaryContainer = OnMintContainer,
    onPrimaryContainer = OnElectricMint,
    secondary = DeepAmber,
    onSecondary = StudioLightSurface,
    secondaryContainer = OnAmberContainer,
    onSecondaryContainer = OnWarmAmber,
    tertiary = DeepViolet,
    onTertiary = StudioLightSurface,
    tertiaryContainer = OnVioletContainer,
    onTertiaryContainer = OnStudioViolet,
    background = StudioPaper,
    onBackground = InkDark,
    surface = StudioLightSurface,
    onSurface = InkDark,
    surfaceVariant = StudioLightVariant,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = StudioLightSurface,
    surfaceContainerLow = StudioLightLow,
    surfaceContainer = StudioLightVariant,
    surfaceContainerHigh = StudioLightHigh,
    outline = LightBorder,
    outlineVariant = StudioLightVariant,
)

private val PulseWaveShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun PulseWaveTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) StudioDarkColorScheme else StudioLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = PulseWaveShapes,
        content = content,
    )
}
