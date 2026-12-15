package com.spockledorf.wellprovisioned.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Well Provisioned colors: galley navy, brass and sea teal on warm neutrals. Used where the
// system offers no dynamic color (Android 11 and older). ThemeContrastTest checks every
// text-on-background pair against WCAG AA (4.5:1).

/** Navy of the app icon's background. */
internal val Navy = Color(0xFF1F4E79)

/** Brass of the app icon's foreground. */
internal val Brass = Color(0xFFE0A526)

internal val LightColors: ColorScheme = lightColorScheme(
    primary = Navy,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E4FF),
    onPrimaryContainer = Color(0xFF001C38),
    inversePrimary = Color(0xFFA2C9FF),
    secondary = Color(0xFF7A5900),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDEA0),
    onSecondaryContainer = Color(0xFF261900),
    tertiary = Color(0xFF00696E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF9CF0F6),
    onTertiaryContainer = Color(0xFF002022),
    background = Color(0xFFFAF9F6),
    onBackground = Color(0xFF1A1C1E),
    surface = Color(0xFFFAF9F6),
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFDFE2EB),
    onSurfaceVariant = Color(0xFF43474E),
    surfaceTint = Navy,
    inverseSurface = Color(0xFF2F3033),
    inverseOnSurface = Color(0xFFF1F0F4),
    outline = Color(0xFF73777F),
    outlineVariant = Color(0xFFC3C6CF),
    surfaceBright = Color(0xFFFAF9F6),
    surfaceDim = Color(0xFFDAD9D6),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F3F0),
    surfaceContainer = Color(0xFFEEEDEA),
    surfaceContainerHigh = Color(0xFFE8E7E4),
    surfaceContainerHighest = Color(0xFFE3E2DF),
)

internal val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFFA2C9FF),
    onPrimary = Color(0xFF00315B),
    primaryContainer = Color(0xFF00487F),
    onPrimaryContainer = Color(0xFFD3E4FF),
    inversePrimary = Navy,
    secondary = Color(0xFFF0BF48),
    onSecondary = Color(0xFF402D00),
    secondaryContainer = Color(0xFF5C4200),
    onSecondaryContainer = Color(0xFFFFDEA0),
    tertiary = Color(0xFF80D4DA),
    onTertiary = Color(0xFF003739),
    tertiaryContainer = Color(0xFF004F53),
    onTertiaryContainer = Color(0xFF9CF0F6),
    background = Color(0xFF121316),
    onBackground = Color(0xFFE3E2E6),
    surface = Color(0xFF121316),
    onSurface = Color(0xFFE3E2E6),
    surfaceVariant = Color(0xFF43474E),
    onSurfaceVariant = Color(0xFFC3C6CF),
    surfaceTint = Color(0xFFA2C9FF),
    inverseSurface = Color(0xFFE3E2E6),
    inverseOnSurface = Color(0xFF2F3033),
    outline = Color(0xFF8D9199),
    outlineVariant = Color(0xFF43474E),
    surfaceBright = Color(0xFF38393C),
    surfaceDim = Color(0xFF121316),
    surfaceContainerLowest = Color(0xFF0D0E11),
    surfaceContainerLow = Color(0xFF1A1C1E),
    surfaceContainer = Color(0xFF1E2022),
    surfaceContainerHigh = Color(0xFF292A2D),
    surfaceContainerHighest = Color(0xFF343538),
)
