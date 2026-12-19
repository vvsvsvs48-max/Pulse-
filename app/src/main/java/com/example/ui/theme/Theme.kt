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

private val PulseDarkColorScheme = darkColorScheme(
    primary = PulseOrange,
    onPrimary = Color.White,
    primaryContainer = PulseOrangeContainerDark,
    onPrimaryContainer = PulseOrangeSoft,
    secondary = SkyRoute,
    onSecondary = Color(0xFF001F2E),
    secondaryContainer = Color(0xFF0D2D42),
    onSecondaryContainer = SkyRoute,
    tertiary = HeartCrimson,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF420A19),
    onTertiaryContainer = HeartCrimsonSoft,
    background = ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = CarbonSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = CarbonSurfaceElevated,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = CarbonSurface,
    surfaceContainer = CarbonSurfaceElevated,
    surfaceContainerHigh = CarbonSurfaceHigh,
    outline = SlateBorderDark,
    error = HeartCrimson,
    onError = Color.White
)

private val PulseLightColorScheme = lightColorScheme(
    primary = PulseOrange,
    onPrimary = Color.White,
    primaryContainer = PulseOrangeContainerLight,
    onPrimaryContainer = Color(0xFF5D1800),
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF075985),
    tertiary = Color(0xFFE11D48),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE4E6),
    onTertiaryContainer = Color(0xFF881337),
    background = DaylightBg,
    onBackground = TextPrimaryLight,
    surface = DaylightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = DaylightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = DaylightSurface,
    surfaceContainerLow = Color(0xFFF9FAFC),
    surfaceContainer = DaylightSurfaceVariant,
    surfaceContainerHigh = Color(0xFFE2E8F0),
    outline = SlateBorderLight,
    error = Color(0xFFDC2626),
    onError = Color.White
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PulseTrackTheme(
    darkTheme: Boolean = true, // Athletic dark telemetry cockpit by default; supports light mode toggle if desired
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) PulseDarkColorScheme else PulseLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
