package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.localization.AppLanguage
import com.example.data.localization.ArabicStrings
import com.example.data.localization.EnglishStrings
import com.example.data.localization.LocalAppLanguage
import com.example.data.localization.LocalAppStrings

private val LightColorScheme = lightColorScheme(
    primary = Obsidian900,
    onPrimary = Color.White,
    primaryContainer = Slate100,
    onPrimaryContainer = Obsidian900,
    secondary = BankingAccent800,
    onSecondary = Color.White,
    secondaryContainer = BankingAccent100,
    onSecondaryContainer = BankingAccent900,
    tertiary = AdminIndigo,
    onTertiary = Color.White,
    tertiaryContainer = AdminIndigoLight,
    onTertiaryContainer = AdminIndigoDark,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = ExpenseRed,
    onError = Color.White,
    errorContainer = ExpenseRedContainer,
    onErrorContainer = Color(0xFF7A271A),
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFF1F5F9),
    onPrimary = Obsidian950,
    primaryContainer = Obsidian800,
    onPrimaryContainer = Color(0xFFF1F5F9),
    secondary = BankingAccent400,
    onSecondary = Obsidian950,
    secondaryContainer = BankingAccent900,
    onSecondaryContainer = BankingAccent100,
    tertiary = Color(0xFF93B4D8),
    onTertiary = Obsidian950,
    tertiaryContainer = AdminIndigoDark,
    onTertiaryContainer = AdminIndigoLight,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = Color(0xFFF97066),
    onError = Color(0xFF3B1513),
    errorContainer = ExpenseRedDarkContainer,
    onErrorContainer = Color(0xFFFECDCA),
)

// Crisp, disciplined executive banking corner radii
val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun ElAbTransferTheme(
    darkTheme: Boolean = false,
    language: AppLanguage = AppLanguage.AR,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val strings = if (language == AppLanguage.AR) ArabicStrings else EnglishStrings

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalAppLanguage provides language,
        LocalAppStrings provides strings,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
