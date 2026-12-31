package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Executive Private Banking Palette
// Restrained Obsidian / Charcoal / Slate / Crisp White with one muted Deep Forest accent.

val Obsidian950 = Color(0xFF0A0C0F)
val Obsidian900 = Color(0xFF111418)
val Obsidian850 = Color(0xFF161A20)
val Obsidian800 = Color(0xFF1D222A)
val Obsidian700 = Color(0xFF282F3A)

val Slate600 = Color(0xFF475569)
val Slate500 = Color(0xFF64748B)
val Slate400 = Color(0xFF94A3B8)
val Slate300 = Color(0xFFCBD5E1)
val Slate200 = Color(0xFFE2E8F0)
val Slate100 = Color(0xFFF1F5F9)
val Slate50 = Color(0xFFF7F8FA)

// Disciplined Single Brand Accent — Muted Deep Banking Emerald
val BankingAccent900 = Color(0xFF092E26)
val BankingAccent800 = Color(0xFF0D4A3E)
val BankingAccent700 = Color(0xFF115E4F)
val BankingAccent600 = Color(0xFF157360)
val BankingAccent400 = Color(0xFF3FA38D)
val BankingAccent100 = Color(0xFFE3F1ED)
val BankingAccent50 = Color(0xFFF0F7F5)

// Compatibility aliases mapped to the restrained banking palette (no bright/playful hues)
val Emerald900 = Obsidian900
val Emerald800 = BankingAccent800
val Emerald700 = BankingAccent700
val Emerald600 = BankingAccent600
val Emerald500 = BankingAccent600
val Emerald400 = BankingAccent400
val Emerald200 = BankingAccent100
val Emerald100 = BankingAccent100
val Emerald50 = BankingAccent50

val Gold700 = Color(0xFF5C4B32)
val Gold600 = Color(0xFF7D6644)
val Gold500 = Color(0xFF9A8059)
val Gold400 = Color(0xFFB5A07D)
val Gold100 = Color(0xFFF3EFE8)
val Gold900 = Color(0xFF2C2316)

// Neutral Surfaces — Light (Private Banking Crisp White & Slate)
val LightBackground = Slate50
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Slate100
val LightOutline = Slate300
val LightOutlineVariant = Slate200
val LightOnSurface = Color(0xFF0F172A)
val LightOnSurfaceVariant = Slate500

// Neutral Surfaces — Dark (Obsidian Charcoal)
val DarkBackground = Obsidian950
val DarkSurface = Obsidian900
val DarkSurfaceVariant = Obsidian800
val DarkOutline = Color(0xFF323945)
val DarkOutlineVariant = Color(0xFF222831)
val DarkOnSurface = Color(0xFFF1F5F9)
val DarkOnSurfaceVariant = Color(0xFF9AA4B2)

// Semantic Status Colors (Calm, institutional tones)
val IncomeGreen = Color(0xFF157360)
val ExpenseRed = Color(0xFFB42318)
val ExpenseRedContainer = Color(0xFFFEE4E2)
val ExpenseRedDarkContainer = Color(0xFF3B1513)
val AdminIndigo = Color(0xFF1E3A5F)
val AdminIndigoLight = Color(0xFFE6EEF6)
val AdminIndigoDark = Color(0xFF17273C)
val WarningAmber = Color(0xFF9A6700)
val WarningAmberContainer = Color(0xFFFAF0DC)
val WarningAmberDark = Color(0xFF362506)

// Refined Monochrome & Muted Metallic Avatar Preset Pairs (8 executive presets)
val AvatarPresetColors: List<Pair<Color, Color>> = listOf(
    Color(0xFF0F172A) to Color(0xFF334155),
    Color(0xFF0D4A3E) to Color(0xFF1D6B5B),
    Color(0xFF1E3A5F) to Color(0xFF335C8A),
    Color(0xFF27272A) to Color(0xFF52525B),
    Color(0xFF3F3B36) to Color(0xFF6B6359),
    Color(0xFF1F2937) to Color(0xFF4B5563),
    Color(0xFF3B2830) to Color(0xFF634652),
    Color(0xFF16333B) to Color(0xFF2D5964),
)
