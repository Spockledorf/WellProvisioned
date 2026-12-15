package com.spockledorf.wellprovisioned.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every text color on every background it is drawn on reaches WCAG AA, 4.5:1. */
class ThemeContrastTest {

    @Test
    fun lightColorsAreReadable() = assertReadable("light", LightColors)

    @Test
    fun darkColorsAreReadable() = assertReadable("dark", DarkColors)

    private fun assertReadable(name: String, c: ColorScheme) {
        val surfaces = mapOf(
            "surface" to c.surface,
            "background" to c.background,
            "surfaceContainerLowest" to c.surfaceContainerLowest,
            "surfaceContainerLow" to c.surfaceContainerLow,
            "surfaceContainer" to c.surfaceContainer,
            "surfaceContainerHigh" to c.surfaceContainerHigh,
            "surfaceContainerHighest" to c.surfaceContainerHighest,
            "surfaceVariant" to c.surfaceVariant,
        )
        val pairs = buildMap {
            put("onPrimary on primary", c.onPrimary to c.primary)
            put("onPrimaryContainer on primaryContainer", c.onPrimaryContainer to c.primaryContainer)
            put("onSecondary on secondary", c.onSecondary to c.secondary)
            put("onSecondaryContainer on secondaryContainer", c.onSecondaryContainer to c.secondaryContainer)
            put("onTertiary on tertiary", c.onTertiary to c.tertiary)
            put("onTertiaryContainer on tertiaryContainer", c.onTertiaryContainer to c.tertiaryContainer)
            put("onError on error", c.onError to c.error)
            put("onErrorContainer on errorContainer", c.onErrorContainer to c.errorContainer)
            put("inverseOnSurface on inverseSurface (snackbar)", c.inverseOnSurface to c.inverseSurface)
            put("inversePrimary on inverseSurface (snackbar action)", c.inversePrimary to c.inverseSurface)
            surfaces.forEach { (surface, color) ->
                put("onSurface on $surface", c.onSurface to color)
                put("onSurfaceVariant on $surface", c.onSurfaceVariant to color)
                // Text buttons, section headers, links.
                put("primary on $surface", c.primary to color)
                put("error on $surface", c.error to color)
            }
        }
        val failing = pairs.mapNotNull { (label, colors) ->
            val ratio = contrast(colors.first, colors.second)
            if (ratio < AA) "$label: ${"%.2f".format(ratio)}" else null
        }
        assertTrue("$name scheme below 4.5:1:\n" + failing.joinToString("\n"), failing.isEmpty())
    }

    private fun contrast(a: Color, b: Color): Double {
        val (light, dark) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (light + 0.05) / (dark + 0.05)
    }

    private fun luminance(color: Color): Double {
        fun channel(value: Float): Double =
            if (value <= 0.03928f) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }

    private companion object {
        const val AA = 4.5
    }
}
