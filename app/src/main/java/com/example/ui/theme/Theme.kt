package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SolaceDarkColorScheme = darkColorScheme(
    primary = SolaceCyan,
    onPrimary = SolaceBlack,
    primaryContainer = SolaceDeepCyan,
    onPrimaryContainer = SolaceIceCyan,
    secondary = SolaceIceCyan,
    onSecondary = SolaceBlack,
    secondaryContainer = SolaceSlateSurface,
    onSecondaryContainer = SolaceWhite,
    tertiary = SolaceSilver,
    onTertiary = SolaceBlack,
    background = SolaceBlack,
    onBackground = SolaceWhite,
    surface = SolaceObsidian,
    onSurface = SolaceWhite,
    surfaceVariant = SolaceGraphite,
    onSurfaceVariant = SolaceSilver,
    surfaceContainerLowest = SolaceBlack,
    surfaceContainerLow = SolaceObsidian,
    surfaceContainer = SolaceGraphite,
    surfaceContainerHigh = SolaceSlateSurface,
    surfaceContainerHighest = SolaceHairline,
    outline = SolaceHairline,
    outlineVariant = SolaceDimGrey,
    error = SolaceError,
    onError = SolaceBlack,
    errorContainer = SolaceErrorContainer,
    onErrorContainer = SolaceError
)

private val SolaceShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun SolaceTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SolaceDarkColorScheme,
        typography = SolaceTypography,
        shapes = SolaceShapes,
        content = content
    )
}
