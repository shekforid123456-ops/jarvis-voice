package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val JarvisDarkColorScheme = darkColorScheme(
    primary = JarvisCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = JarvisTealContainer,
    onPrimaryContainer = JarvisCyanGlow,
    secondary = JarvisEmerald,
    onSecondary = ObsidianVoid,
    secondaryContainer = JarvisEmeraldContainer,
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = JarvisAmber,
    onTertiary = ObsidianVoid,
    tertiaryContainer = JarvisAmberContainer,
    onTertiaryContainer = Color(0xFFFDE68A),
    background = ObsidianVoid,
    onBackground = IceWhite,
    surface = ObsidianSurface,
    onSurface = IceWhite,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = SteelMuted,
    surfaceContainerHigh = ObsidianCardHigh,
    outline = ObsidianOutline,
    error = JarvisCoral,
    onError = Color.White,
    errorContainer = JarvisCoralContainer,
    onErrorContainer = Color(0xFFFECDD3)
)

private val JarvisLightColorScheme = lightColorScheme(
    primary = DaylightCyan,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = JarvisEmerald,
    onSecondary = Color.White,
    tertiary = JarvisAmber,
    onTertiary = Color.White,
    background = DaylightCanvas,
    onBackground = DaylightText,
    surface = DaylightSurface,
    onSurface = DaylightText,
    surfaceVariant = DaylightCard,
    onSurfaceVariant = DaylightMuted,
    outline = Color(0xFFCBD5E1),
    error = JarvisCoral,
    onError = Color.White
)

@Composable
fun JarvisVoiceTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) JarvisDarkColorScheme else JarvisLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = JarvisTypography,
        content = content
    )
}
