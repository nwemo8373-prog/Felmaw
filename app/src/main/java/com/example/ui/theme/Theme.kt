package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val NegmDarkScheme = darkColorScheme(
    primary = CrimsonPrimary,
    onPrimary = CrispWhite,
    primaryContainer = CrimsonDark,
    onPrimaryContainer = CrispWhite,
    secondary = NeonCyan,
    onSecondary = ObsidianBlack,
    secondaryContainer = ElevatedPanel,
    onSecondaryContainer = NeonCyan,
    tertiary = DriftGold,
    onTertiary = ObsidianBlack,
    background = ObsidianBlack,
    onBackground = CrispWhite,
    surface = CarbonSurface,
    onSurface = CrispWhite,
    surfaceVariant = SmokedAsphalt,
    onSurfaceVariant = SilverMuted,
    outline = BorderSteel,
    outlineVariant = ElevatedPanel
)

private val NegmShapes = Shapes(
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(18.dp)
)

@Composable
fun MyApplicationTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NegmDarkScheme,
        typography = NegmTypography,
        shapes = NegmShapes,
        content = content
    )
}
