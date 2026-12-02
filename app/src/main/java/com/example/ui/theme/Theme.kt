package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val ArrowPuzzleLightScheme = lightColorScheme(
    primary = SkyBlueArrow,
    onPrimary = Color.White,
    primaryContainer = SkyBlueArrowLight,
    onPrimaryContainer = NavyArrowPrimary,
    secondary = NavyArrowPrimary,
    onSecondary = Color.White,
    secondaryContainer = SurfacePillGray,
    onSecondaryContainer = TextDarkNavy,
    tertiary = EmeraldSuccess,
    onTertiary = Color.White,
    error = CollisionRed,
    onError = Color.White,
    errorContainer = CollisionRedLight,
    onErrorContainer = CollisionRed,
    background = AppBackground,
    onBackground = TextDarkNavy,
    surface = SurfaceWhite,
    onSurface = TextDarkNavy,
    surfaceVariant = SurfacePillGray,
    onSurfaceVariant = TextSlateGray,
    outline = BoardCardBorder
)

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ArrowPuzzleLightScheme,
        typography = Typography,
        content = content
    )
}
