// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import io.github.soloincode.savekey.data.AppSettings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * The SaveKey colours, as in the iPhone app (Shared/Theme.swift, AccentColor):
 * - the logo's slate #283438 (dark background), orange #f15a30 (icon tiles) and ivory #fffff0
 *   (text in dark mode, like the logo's mark);
 * - light mode: the iPhone's light grey background with white rows;
 * - buttons, links and the copy/show icons in the iPhone's blue accent colour;
 * - other colours are the iOS system colours.
 */
@Immutable
data class SaveKeyPalette(
    val background: Color,
    val row: Color,
    val text: Color,
    val secondaryText: Color,
    val tertiaryText: Color,
    val separator: Color,
    val searchFill: Color,
    /** The round "glass" buttons in the navigation bar (iOS 26 style). */
    val glass: Color,
    val iconTile: Color,
    val iconSymbol: Color,
    val accent: Color,
    val red: Color,
    val blue: Color,
    val green: Color,
    val yellow: Color,
    val orange: Color,
    val mint: Color,
    val isDark: Boolean,
)

object SaveKeyColors {
    val Slate = Color(0xFF283438)
    val SlateRow = Color(0xFF334247)
    val Orange = Color(0xFFF15A30)
    val Ivory = Color(0xFFFFFFF0)

    val Light = SaveKeyPalette(
        background = Color(0xFFF2F2F7), // systemGroupedBackground
        row = Color.White, // secondarySystemGroupedBackground
        text = Color.Black,
        secondaryText = Color(0x993C3C43),
        tertiaryText = Color(0x4D3C3C43),
        separator = Color(0x4A3C3C43),
        searchFill = Color(0x1F767680),
        glass = Color.White,
        iconTile = Slate, // orange symbol on a slate tile
        iconSymbol = Orange,
        accent = Color(0xFF336BC7), // AccentColor (light)
        red = Color(0xFFFF3B30),
        blue = Color(0xFF007AFF),
        green = Color(0xFF34C759),
        yellow = Color(0xFFFFCC00),
        orange = Color(0xFFFF9500),
        mint = Color(0xFF00C7BE),
        isDark = false,
    )

    val Dark = SaveKeyPalette(
        background = Slate,
        row = SlateRow,
        text = Ivory,
        secondaryText = Color(0x99FFFFF0),
        tertiaryText = Color(0x4DFFFFF0),
        separator = Color(0x33FFFFFF),
        searchFill = Color(0x3D767680),
        glass = Color(0xFF3D4C52),
        iconTile = Orange, // slate symbol on an orange tile
        iconSymbol = Slate,
        accent = Color(0xFF669EF5), // AccentColor (dark)
        red = Color(0xFFFF453A),
        blue = Color(0xFF0A84FF),
        green = Color(0xFF30D158),
        yellow = Color(0xFFFFD60A),
        orange = Color(0xFFFF9F0A),
        mint = Color(0xFF63E6E2),
        isDark = true,
    )
}

/** iOS-like sizes: large bold list titles, 17 pt semibold bar titles. */
private val SaveKeyTypography = Typography().let { base ->
    base.copy(
        headlineMedium = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
        titleLarge = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.copy(fontSize = 17.sp),
    )
}

val LocalPalette = staticCompositionLocalOf { SaveKeyColors.Light }

/** The current SaveKey colours: `SK.colors.row`, `SK.colors.accent`… */
object SK {
    val colors: SaveKeyPalette
        @Composable get() = LocalPalette.current
}

@Composable
fun SaveKeyTheme(dark: Boolean = appearanceIsDark(), content: @Composable () -> Unit) {
    val p = if (dark) SaveKeyColors.Dark else SaveKeyColors.Light
    // Material components (dialogs, menus, text fields) pick up the same colours.
    val scheme = if (dark) {
        darkColorScheme(
            primary = p.accent, onPrimary = Color.White,
            secondary = p.accent, onSecondary = Color.White,
            background = p.background, onBackground = p.text,
            surface = p.row, onSurface = p.text,
            surfaceVariant = p.row, onSurfaceVariant = p.secondaryText,
            surfaceContainer = p.row, surfaceContainerHigh = p.row, surfaceContainerHighest = p.row,
            inverseSurface = SaveKeyColors.Ivory, inverseOnSurface = SaveKeyColors.Slate,
            error = p.red, outline = p.separator, outlineVariant = p.separator,
        )
    } else {
        lightColorScheme(
            primary = p.accent, onPrimary = Color.White,
            secondary = p.accent, onSecondary = Color.White,
            background = p.background, onBackground = p.text,
            surface = p.row, onSurface = p.text,
            surfaceVariant = p.row, onSurfaceVariant = p.secondaryText,
            surfaceContainer = p.row, surfaceContainerHigh = p.row, surfaceContainerHighest = p.row,
            inverseSurface = SaveKeyColors.Slate, inverseOnSurface = Color.White,
            error = p.red, outline = p.separator, outlineVariant = p.separator,
        )
    }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = SaveKeyTypography, content = content)
    }
}

/** Dark or light, from Settings → Appearance (Automatic follows the phone). */
@Composable
fun appearanceIsDark(): Boolean = when (AppSettings.appearance) {
    AppSettings.Appearance.SYSTEM -> isSystemInDarkTheme()
    AppSettings.Appearance.LIGHT -> false
    AppSettings.Appearance.DARK -> true
}
