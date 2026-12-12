package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Base Obsidian Surfaces
val ObsidianBg = Color(0xFF070B14)
val ObsidianSurface = Color(0xFF0F172A)
val ObsidianSurfaceVariant = Color(0xFF16213A)
val ObsidianOutline = Color(0xFF283552)
val TextPrimaryDark = Color(0xFFF1F5F9)
val TextSecondaryDark = Color(0xFF94A3B8)

// Light Mode Surfaces
val CloudBg = Color(0xFFF4F7FB)
val CloudSurface = Color(0xFFFFFFFF)
val CloudSurfaceVariant = Color(0xFFE6EDF7)
val CloudOutline = Color(0xFFCBD5E1)
val TextPrimaryLight = Color(0xFF0F172A)
val TextSecondaryLight = Color(0xFF475569)

// Semantic Status Colors
val VerifiedMint = Color(0xFF34D399)
val CallDangerRose = Color(0xFFFB7185)
val AiVioletGlow = Color(0xFFA78BFA)
val WarningAmber = Color(0xFFFBBF24)

// Theme Accent Presets
enum class AccentThemePreset(
    val displayName: String,
    val primaryDark: Color,
    val secondaryDark: Color,
    val tertiaryDark: Color,
    val primaryLight: Color,
    val secondaryLight: Color,
    val tertiaryLight: Color
) {
    CYAN_CIPHER(
        displayName = "Electric Cyan",
        primaryDark = Color(0xFF00E5FF),
        secondaryDark = Color(0xFF34D399),
        tertiaryDark = Color(0xFFA78BFA),
        primaryLight = Color(0xFF007EA7),
        secondaryLight = Color(0xFF059669),
        tertiaryLight = Color(0xFF6D28D9)
    ),
    VIOLET_PULSE(
        displayName = "Violet Pulse",
        primaryDark = Color(0xFFA78BFA),
        secondaryDark = Color(0xFFF472B6),
        tertiaryDark = Color(0xFF38BDF8),
        primaryLight = Color(0xFF6D28D9),
        secondaryLight = Color(0xFFDB2777),
        tertiaryLight = Color(0xFF0284C7)
    ),
    EMERALD_MATRIX(
        displayName = "Emerald Matrix",
        primaryDark = Color(0xFF10B981),
        secondaryDark = Color(0xFFA3E635),
        tertiaryDark = Color(0xFF2DD4BF),
        primaryLight = Color(0xFF047857),
        secondaryLight = Color(0xFF4D7C0F),
        tertiaryLight = Color(0xFF0D9488)
    ),
    CORAL_SUNSET(
        displayName = "Sunset Coral",
        primaryDark = Color(0xFFFB7185),
        secondaryDark = Color(0xFFFBBF24),
        tertiaryDark = Color(0xFF38BDF8),
        primaryLight = Color(0xFFE11D48),
        secondaryLight = Color(0xFFD97706),
        tertiaryLight = Color(0xFF0284C7)
    ),
    GOLD_OBSIDIAN(
        displayName = "Champagne Gold",
        primaryDark = Color(0xFFF59E0B),
        secondaryDark = Color(0xFFFDE68A),
        tertiaryDark = Color(0xFF34D399),
        primaryLight = Color(0xFFB45309),
        secondaryLight = Color(0xFF92400E),
        tertiaryLight = Color(0xFF047857)
    )
}
