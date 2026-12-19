package com.fayoumride.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = OasisTeal,
    onPrimary = Color.White,
    primaryContainer = OasisTealContainer,
    onPrimaryContainer = OnOasisTealContainer,
    secondary = DesertAmber,
    onSecondary = Color.White,
    secondaryContainer = DesertAmberContainer,
    onSecondaryContainer = OnDesertAmberContainer,
    tertiary = LakeBlue,
    onTertiary = Color.White,
    tertiaryContainer = LakeBlueContainer,
    onTertiaryContainer = Color(0xFF0C4A6E),
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    error = RejectRed,
    onError = Color.White,
    errorContainer = RejectRedContainer,
    onErrorContainer = Color(0xFF7F1D1D)
)

private val DarkColors = darkColorScheme(
    primary = OasisTealLight,
    onPrimary = Color(0xFF003730),
    primaryContainer = OasisTealDark,
    onPrimaryContainer = OasisTealContainer,
    secondary = DesertAmberLight,
    onSecondary = Color(0xFF451A03),
    secondaryContainer = Color(0xFF78350F),
    onSecondaryContainer = DesertAmberContainer,
    tertiary = Color(0xFF38BDF8),
    onTertiary = Color(0xFF082F49),
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = RejectRedContainer
)

@Composable
fun FayoumRideTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
