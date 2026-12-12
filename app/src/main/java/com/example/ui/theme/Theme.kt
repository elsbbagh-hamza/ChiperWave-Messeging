package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class ThemeMode {
    OBSIDIAN_DARK,
    DAYLIGHT_CLOUD,
    SYSTEM
}

enum class BubbleStyle(val displayName: String) {
    GLASS_PILL("Glass Pill"),
    SHARP_CYBER("Cyber Edge"),
    SOFT_CLOUD("Soft Cloud"),
    NEON_OUTLINE("Neon Frame")
}

enum class WallpaperPattern(val displayName: String) {
    ACOUSTIC_WAVES("Acoustic Waves"),
    CRYPTO_GRID("Cipher Grid"),
    STARFIELD("Starfield"),
    PURE_GRADIENT("Clean Gradient")
}

val CipherWaveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun CipherWaveTheme(
    preset: AccentThemePreset = AccentThemePreset.CYAN_CIPHER,
    themeMode: ThemeMode = ThemeMode.OBSIDIAN_DARK,
    fontScaleMultiplier: Float = 1.0f,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.OBSIDIAN_DARK -> true
        ThemeMode.DAYLIGHT_CLOUD -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = if (useDark) {
        darkColorScheme(
            primary = preset.primaryDark,
            onPrimary = Color(0xFF04121C),
            primaryContainer = preset.primaryDark.copy(alpha = 0.16f),
            onPrimaryContainer = preset.primaryDark,
            secondary = preset.secondaryDark,
            onSecondary = Color(0xFF041A12),
            secondaryContainer = preset.secondaryDark.copy(alpha = 0.16f),
            onSecondaryContainer = preset.secondaryDark,
            tertiary = preset.tertiaryDark,
            onTertiary = Color(0xFF130826),
            tertiaryContainer = preset.tertiaryDark.copy(alpha = 0.18f),
            onTertiaryContainer = preset.tertiaryDark,
            background = ObsidianBg,
            onBackground = TextPrimaryDark,
            surface = ObsidianSurface,
            onSurface = TextPrimaryDark,
            surfaceVariant = ObsidianSurfaceVariant,
            onSurfaceVariant = TextSecondaryDark,
            outline = ObsidianOutline,
            error = CallDangerRose,
            onError = Color(0xFF2B0710)
        )
    } else {
        lightColorScheme(
            primary = preset.primaryLight,
            onPrimary = Color.White,
            primaryContainer = preset.primaryLight.copy(alpha = 0.12f),
            onPrimaryContainer = preset.primaryLight,
            secondary = preset.secondaryLight,
            onSecondary = Color.White,
            secondaryContainer = preset.secondaryLight.copy(alpha = 0.12f),
            onSecondaryContainer = preset.secondaryLight,
            tertiary = preset.tertiaryLight,
            onTertiary = Color.White,
            tertiaryContainer = preset.tertiaryLight.copy(alpha = 0.12f),
            onTertiaryContainer = preset.tertiaryLight,
            background = CloudBg,
            onBackground = TextPrimaryLight,
            surface = CloudSurface,
            onSurface = TextPrimaryLight,
            surfaceVariant = CloudSurfaceVariant,
            onSurfaceVariant = TextSecondaryLight,
            outline = CloudOutline,
            error = Color(0xFFDC2626),
            onError = Color.White
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = buildCipherWaveTypography(fontScaleMultiplier),
        shapes = CipherWaveShapes,
        content = content
    )
}
