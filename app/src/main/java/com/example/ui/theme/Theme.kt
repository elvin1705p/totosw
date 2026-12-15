package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = PurpleVibrant,
    onPrimary = Color.White,
    primaryContainer = PurpleContainerDark,
    onPrimaryContainer = PurpleSoft,
    secondary = PurpleBright,
    onSecondary = Color.White,
    secondaryContainer = CharcoalCard,
    onSecondaryContainer = TextPrimaryDark,
    tertiary = PurpleSoft,
    onTertiary = CharcoalBg,
    tertiaryContainer = PurpleContainerDark,
    onTertiaryContainer = PurpleSoft,
    background = CharcoalBg,
    onBackground = TextPrimaryDark,
    surface = CharcoalSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = CharcoalCard,
    onSurfaceVariant = TextSecondaryDark,
    outline = CharcoalBorder,
    error = CoralError,
    onError = Color.White,
    errorContainer = CoralContainer,
    onErrorContainer = CoralError
)

private val LightColorScheme = lightColorScheme(
    primary = PurpleDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF3B0764),
    secondary = PurpleVibrant,
    onSecondary = Color.White,
    secondaryContainer = IceElevated,
    onSecondaryContainer = TextPrimaryLight,
    tertiary = PurpleBright,
    onTertiary = Color.White,
    background = IceBg,
    onBackground = TextPrimaryLight,
    surface = IceSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = IceElevated,
    onSurfaceVariant = TextSecondaryLight,
    outline = IceBorder,
    error = CoralError,
    onError = Color.White
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun BeamSwitchTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
