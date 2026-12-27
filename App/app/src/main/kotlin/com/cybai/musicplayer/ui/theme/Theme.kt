package com.cybai.musicplayer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = MintGreen,
    onPrimary = Ink,
    primaryContainer = Color(0xFF1E4024),
    onPrimaryContainer = MintGreen,
    secondary = Color(0xFFB4CCB8),
    onSecondary = Ink,
    secondaryContainer = Color(0xFF26352A),
    onSecondaryContainer = Color(0xFFD3E8D6),
    tertiary = LightMint,
    onTertiary = Ink,
    background = Ink,
    onBackground = InkText,
    surface = Ink,
    onSurface = InkText,
    surfaceVariant = InkHigh,
    onSurfaceVariant = InkTextMuted,
    surfaceContainerLowest = Ink,
    surfaceContainerLow = Color(0xFF101411),
    surfaceContainer = InkRaised,
    surfaceContainerHigh = Color(0xFF1C221E),
    surfaceContainerHighest = InkHigh,
    surfaceTint = MintGreen,
    outline = Color(0xFF6F7B73),
    outlineVariant = Color(0xFF323B35),
    inverseSurface = Color(0xFFDDE5DF),
    inverseOnSurface = Color(0xFF1A211C),
    inversePrimary = DarkGreen
)

private val LightColorScheme = lightColorScheme(
    primary = DarkGreen,
    onPrimary = White,
    primaryContainer = Color(0xFFC4EFC6),
    onPrimaryContainer = Color(0xFF0B3510),
    secondary = Color(0xFF4C6350),
    onSecondary = White,
    secondaryContainer = Color(0xFFDDEADF),
    onSecondaryContainer = Color(0xFF14251A),
    tertiary = Color(0xFF3B6470),
    background = Color(0xFFFAFCFA),
    onBackground = Color(0xFF141A16),
    surface = Color(0xFFFAFCFA),
    onSurface = Color(0xFF141A16),
    surfaceVariant = Color(0xFFE3EAE4),
    onSurfaceVariant = Color(0xFF4B564E),
    surfaceContainerLowest = White,
    surfaceContainerLow = Color(0xFFF3F7F3),
    surfaceContainer = Color(0xFFEDF2ED),
    surfaceContainerHigh = Color(0xFFE7EDE8),
    surfaceContainerHighest = Color(0xFFE1E8E2),
    surfaceTint = DarkGreen,
    outline = Color(0xFF748077),
    outlineVariant = Color(0xFFC5CFC7),
    inverseSurface = Color(0xFF29312B),
    inverseOnSurface = Color(0xFFEDF3EE),
    inversePrimary = MintGreen
)

private val MusicShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MusicZTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = Typography,
        shapes = MusicShapes,
        content = content
    )
}
