package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val MopioDarkColorScheme = darkColorScheme(
    primary = MopioGold,
    onPrimary = Color.Black,
    secondary = DeckACyan,
    onSecondary = Color.Black,
    tertiary = DeckBCrimson,
    onTertiary = Color.White,
    background = StudioBg,
    onBackground = TextPrimary,
    surface = StudioSurface,
    onSurface = TextPrimary,
    surfaceVariant = StudioPanel,
    onSurfaceVariant = TextSecondary,
    outline = StudioPanelBorder
)

@Composable
fun MopioDjTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MopioDarkColorScheme,
        typography = MopioTypography,
        content = content
    )
}
