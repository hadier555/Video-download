package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = VioletPrimary,
    onPrimary = Color.White,
    primaryContainer = VioletContainerLight,
    onPrimaryContainer = OnVioletContainerLight,
    secondary = BlueSecondary,
    onSecondary = Color.White,
    secondaryContainer = BlueContainerLight,
    onSecondaryContainer = OnBlueContainerLight,
    tertiary = IndigoTertiary,
    onTertiary = Color.White,
    background = PearlBg,
    onBackground = TextPrimaryLight,
    surface = PearlSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = PearlSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = PearlSurface,
    surfaceContainerLow = Color(0xFFFCFCFF),
    surfaceContainer = PearlSurfaceVariant,
    surfaceContainerHigh = PearlSurfaceHigh,
    surfaceContainerHighest = Color(0xFFDDD8F8),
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
    secondary = BlueSecondaryDark,
    onSecondary = Color(0xFF0A2540),
    secondaryContainer = BlueContainerDark,
    onSecondaryContainer = OnBlueContainerDark,
    tertiary = OrchidSecondaryDark,
    onTertiary = Color(0xFF2B0A47),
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
    surfaceContainerHighest = Color(0xFF392E61),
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

fun brandGradientBrush(
    primary: Color = VioletPrimary,
    secondary: Color = BlueSecondary
): Brush = Brush.linearGradient(colors = listOf(primary, secondary))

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
