package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val JarvisDarkColorScheme = darkColorScheme(
    primary = JarvisCyanGlow,
    onPrimary = ObsidianVoid,
    primaryContainer = JarvisTealContainer,
    onPrimaryContainer = Color(0xFFBAE6FD),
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
    primaryContainer = DaylightCyanContainer,
    onPrimaryContainer = DaylightCyanOnContainer,
    secondary = DaylightEmerald,
    onSecondary = Color.White,
    secondaryContainer = DaylightEmeraldContainer,
    onSecondaryContainer = DaylightEmeraldOnContainer,
    tertiary = DaylightAmber,
    onTertiary = Color.White,
    tertiaryContainer = DaylightAmberContainer,
    onTertiaryContainer = DaylightAmberOnContainer,
    background = DaylightCanvas,
    onBackground = DaylightText,
    surface = DaylightSurface,
    onSurface = DaylightText,
    surfaceVariant = DaylightCard,
    onSurfaceVariant = DaylightMuted,
    surfaceContainerHigh = DaylightCardHigh,
    outline = DaylightOutline,
    error = DaylightCoral,
    onError = Color.White,
    errorContainer = DaylightCoralContainer,
    onErrorContainer = DaylightCoralOnContainer
)

@Composable
fun JarvisVoiceTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) JarvisDarkColorScheme else JarvisLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = JarvisTypography,
        content = content
    )
}
