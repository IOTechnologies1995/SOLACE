package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.model.SolaceThemePreset

@Immutable
data class SolacePalette(
    val background: Color,
    val surface: Color,
    val graphite: Color,
    val slateSurface: Color,
    val hairline: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentDeep: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val dimGrey: Color,
    val error: Color = Color(0xFFFF6B7A),
    val errorContainer: Color = Color(0xFF331218)
)

val CyanSolacePalette = SolacePalette(
    background = Color(0xFF05070A),
    surface = Color(0xFF0B1016),
    graphite = Color(0xFF121922),
    slateSurface = Color(0xFF1A2330),
    hairline = Color(0xFF233040),
    accent = Color(0xFF00E5FF),
    accentSoft = Color(0xFF84F5FF),
    accentDeep = Color(0xFF052E38),
    textPrimary = Color(0xFFF4F8FB),
    textSecondary = Color(0xFFA8B5C4),
    textMuted = Color(0xFF6B7B8C),
    dimGrey = Color(0xFF394654)
)

val EmeraldSolacePalette = SolacePalette(
    background = Color(0xFF040907),
    surface = Color(0xFF0A120E),
    graphite = Color(0xFF111C16),
    slateSurface = Color(0xFF192820),
    hairline = Color(0xFF22382C),
    accent = Color(0xFF00F5A0),
    accentSoft = Color(0xFF86FFD4),
    accentDeep = Color(0xFF063322),
    textPrimary = Color(0xFFF2FBF7),
    textSecondary = Color(0xFFA4BCB0),
    textMuted = Color(0xFF698276),
    dimGrey = Color(0xFF34473E)
)

val AmberSolacePalette = SolacePalette(
    background = Color(0xFF0A0805),
    surface = Color(0xFF14100A),
    graphite = Color(0xFF1E1810),
    slateSurface = Color(0xFF2A2217),
    hairline = Color(0xFF3D3121),
    accent = Color(0xFFFFB020),
    accentSoft = Color(0xFFFFDE8A),
    accentDeep = Color(0xFF3D2706),
    textPrimary = Color(0xFFFBF8F2),
    textSecondary = Color(0xFFC4B7A4),
    textMuted = Color(0xFF8C7E6A),
    dimGrey = Color(0xFF4F4538)
)

val CrimsonSolacePalette = SolacePalette(
    background = Color(0xFF0A0507),
    surface = Color(0xFF140B0E),
    graphite = Color(0xFF1E1116),
    slateSurface = Color(0xFF2B181F),
    hairline = Color(0xFF3F232D),
    accent = Color(0xFFFF3B5C),
    accentSoft = Color(0xFFFF9AAD),
    accentDeep = Color(0xFF3E0A16),
    textPrimary = Color(0xFFFDF5F7),
    textSecondary = Color(0xFFC4AAB1),
    textMuted = Color(0xFF8A6D75),
    dimGrey = Color(0xFF4F3840)
)

val MonochromeSolacePalette = SolacePalette(
    background = Color(0xFF050608),
    surface = Color(0xFF0E1014),
    graphite = Color(0xFF161920),
    slateSurface = Color(0xFF20252E),
    hairline = Color(0xFF303642),
    accent = Color(0xFFF4F8FB),
    accentSoft = Color(0xFFC5D0DC),
    accentDeep = Color(0xFF252A33),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFB3BCC6),
    textMuted = Color(0xFF77818D),
    dimGrey = Color(0xFF424A54)
)

fun paletteFor(preset: SolaceThemePreset): SolacePalette = when (preset) {
    SolaceThemePreset.CYAN -> CyanSolacePalette
    SolaceThemePreset.EMERALD -> EmeraldSolacePalette
    SolaceThemePreset.AMBER -> AmberSolacePalette
    SolaceThemePreset.CRIMSON -> CrimsonSolacePalette
    SolaceThemePreset.MONOCHROME -> MonochromeSolacePalette
}
