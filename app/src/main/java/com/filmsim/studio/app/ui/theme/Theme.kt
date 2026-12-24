package com.filmsim.studio.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

private val FilmSimDarkColorScheme = darkColorScheme(
    primary = FilmColors.Crimson,
    onPrimary = FilmColors.TextPrimary,
    primaryContainer = FilmColors.BurgundyDeep,
    onPrimaryContainer = FilmColors.TextPrimary,
    secondary = FilmColors.AluminumMid,
    onSecondary = FilmColors.Obsidian,
    secondaryContainer = FilmColors.GlassSurfaceElevated,
    onSecondaryContainer = FilmColors.TextPrimary,
    tertiary = FilmColors.QuartzAmber,
    onTertiary = FilmColors.Obsidian,
    background = FilmColors.Obsidian,
    onBackground = FilmColors.TextPrimary,
    surface = FilmColors.GlassSurfaceSolid,
    onSurface = FilmColors.TextPrimary,
    surfaceVariant = FilmColors.GlassSurfaceElevated,
    onSurfaceVariant = FilmColors.TextSecondary,
    outline = FilmColors.GlassBorder,
    outlineVariant = FilmColors.GlassBorderStrong,
    error = FilmColors.CrimsonGlow,
    onError = FilmColors.TextPrimary
)

@Composable
fun FilmSimTheme(
    isRtl: Boolean = false,
    content: @Composable () -> Unit
) {
    val layoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        MaterialTheme(
            colorScheme = FilmSimDarkColorScheme,
            typography = FilmSimTypography,
            content = content
        )
    }
}
