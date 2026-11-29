package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import com.example.model.SolaceThemePreset

val LocalSolacePalette = staticCompositionLocalOf { CyanSolacePalette }

private val SolaceShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun SolaceTheme(
    themePreset: SolaceThemePreset = SolaceThemePreset.CYAN,
    content: @Composable () -> Unit
) {
    val target = paletteFor(themePreset)
    val animSpec = tween<androidx.compose.ui.graphics.Color>(durationMillis = 360)

    val background by animateColorAsState(target.background, animSpec, label = "theme_bg")
    val surface by animateColorAsState(target.surface, animSpec, label = "theme_surface")
    val graphite by animateColorAsState(target.graphite, animSpec, label = "theme_graphite")
    val slateSurface by animateColorAsState(target.slateSurface, animSpec, label = "theme_slate")
    val hairline by animateColorAsState(target.hairline, animSpec, label = "theme_hairline")
    val accent by animateColorAsState(target.accent, animSpec, label = "theme_accent")
    val accentSoft by animateColorAsState(target.accentSoft, animSpec, label = "theme_accent_soft")
    val accentDeep by animateColorAsState(target.accentDeep, animSpec, label = "theme_accent_deep")
    val textPrimary by animateColorAsState(target.textPrimary, animSpec, label = "theme_text_primary")
    val textSecondary by animateColorAsState(target.textSecondary, animSpec, label = "theme_text_secondary")
    val textMuted by animateColorAsState(target.textMuted, animSpec, label = "theme_text_muted")
    val dimGrey by animateColorAsState(target.dimGrey, animSpec, label = "theme_dim_grey")

    val animatedPalette = SolacePalette(
        background = background,
        surface = surface,
        graphite = graphite,
        slateSurface = slateSurface,
        hairline = hairline,
        accent = accent,
        accentSoft = accentSoft,
        accentDeep = accentDeep,
        textPrimary = textPrimary,
        textSecondary = textSecondary,
        textMuted = textMuted,
        dimGrey = dimGrey,
        error = target.error,
        errorContainer = target.errorContainer
    )

    val colorScheme = darkColorScheme(
        primary = animatedPalette.accent,
        onPrimary = animatedPalette.background,
        primaryContainer = animatedPalette.accentDeep,
        onPrimaryContainer = animatedPalette.accentSoft,
        secondary = animatedPalette.accentSoft,
        onSecondary = animatedPalette.background,
        secondaryContainer = animatedPalette.slateSurface,
        onSecondaryContainer = animatedPalette.textPrimary,
        tertiary = animatedPalette.textSecondary,
        onTertiary = animatedPalette.background,
        background = animatedPalette.background,
        onBackground = animatedPalette.textPrimary,
        surface = animatedPalette.surface,
        onSurface = animatedPalette.textPrimary,
        surfaceVariant = animatedPalette.graphite,
        onSurfaceVariant = animatedPalette.textSecondary,
        surfaceContainerLowest = animatedPalette.background,
        surfaceContainerLow = animatedPalette.surface,
        surfaceContainer = animatedPalette.graphite,
        surfaceContainerHigh = animatedPalette.slateSurface,
        surfaceContainerHighest = animatedPalette.hairline,
        outline = animatedPalette.hairline,
        outlineVariant = animatedPalette.dimGrey,
        error = animatedPalette.error,
        onError = animatedPalette.background,
        errorContainer = animatedPalette.errorContainer,
        onErrorContainer = animatedPalette.error
    )

    CompositionLocalProvider(LocalSolacePalette provides animatedPalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SolaceTypography,
            shapes = SolaceShapes,
            content = content
        )
    }
}
