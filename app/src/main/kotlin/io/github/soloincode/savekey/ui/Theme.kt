// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** The logo colours, the same ones the iPhone app uses. */
object SaveKeyColors {
    val Slate = Color(0xFF283438)
    val SlateRow = Color(0xFF33424A) // slightly lighter rows on slate screens
    val Orange = Color(0xFFF15A30)
}

private val Light = lightColorScheme(
    primary = SaveKeyColors.Orange,
    onPrimary = Color.White,
    secondary = SaveKeyColors.Slate,
    onSecondary = Color.White,
)

private val Dark = darkColorScheme(
    primary = SaveKeyColors.Orange,
    onPrimary = Color.White,
    secondary = SaveKeyColors.Orange,
    background = SaveKeyColors.Slate,
    surface = SaveKeyColors.Slate,
    surfaceVariant = SaveKeyColors.SlateRow,
)

@Composable
fun SaveKeyTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
