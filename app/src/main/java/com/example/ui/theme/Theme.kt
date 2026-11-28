package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val FrekansDarkColorScheme =
  darkColorScheme(
    primary = PhosphorGreen,
    onPrimary = ObsidianBunker,
    primaryContainer = PhosphorGreenDim,
    onPrimaryContainer = BoneText,
    secondary = BioAmber,
    onSecondary = ObsidianBunker,
    tertiary = AlarmCrimson,
    onTertiary = BoneText,
    tertiaryContainer = AlarmCrimsonDark,
    onTertiaryContainer = BoneText,
    background = ObsidianBunker,
    onBackground = BoneText,
    surface = BunkerSteel,
    onSurface = BoneText,
    surfaceVariant = BunkerSurfaceVariant,
    onSurfaceVariant = TelemetryMuted,
    outline = BunkerBorder,
    error = AlarmCrimson,
    onError = BoneText,
  )

@Composable
fun FrekansZeroTheme(content: @Composable () -> Unit) {
  MaterialTheme(colorScheme = FrekansDarkColorScheme, typography = AppTypography, content = content)
}
