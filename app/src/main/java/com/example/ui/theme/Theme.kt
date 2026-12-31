package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = VioletPrimary,
    onPrimary = Color.White,
    primaryContainer = VioletContainerLight,
    onPrimaryContainer = OnVioletContainerLight,
    secondary = OrchidSecondary,
    onSecondary = Color.White,
    secondaryContainer = OrchidContainerLight,
    onSecondaryContainer = OnOrchidContainerLight,
    tertiary = IndigoTertiary,
    onTertiary = Color.White,
    background = PearlBg,
    onBackground = TextPrimaryLight,
    surface = PearlSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = PearlSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = PearlSurface,
    surfaceContainerLow = Color(0xFFFAF8FF),
    surfaceContainer = PearlSurfaceVariant,
    surfaceContainerHigh = PearlSurfaceHigh,
    surfaceContainerHighest = Color(0xFFDBD2F7),
    outline = PearlOutline,
    outlineVariant = PearlOutlineVariant,
    error = RoseError,
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = VioletPrimaryDark,
    onPrimary = Color(0xFF220E55),
    primaryContainer = VioletContainerDark,
    onPrimaryContainer = OnVioletContainerDark,
    secondary = OrchidSecondaryDark,
    onSecondary = Color(0xFF3E0342),
    secondaryContainer = OrchidContainerDark,
    onSecondaryContainer = OnOrchidContainerDark,
    tertiary = AmberGold,
    onTertiary = Color(0xFF2B1900),
    background = PlumBg,
    onBackground = TextPrimaryDark,
    surface = PlumSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = PlumSurfaceVariant,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = PlumBg,
    surfaceContainerLow = PlumSurface,
    surfaceContainer = PlumSurfaceVariant,
    surfaceContainerHigh = PlumSurfaceHigh,
    surfaceContainerHighest = Color(0xFF3B2F63),
    outline = PlumOutline,
    outlineVariant = PlumOutlineVariant,
    error = Color(0xFFFB7185),
    onError = Color.White
)

private val ClipFetchShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun ClipFetchTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = ClipFetchShapes,
        content = content
    )
}
