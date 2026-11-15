package dev.trening.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.pow

/** WCAG kontrast tekst/pozadina >= 4.5:1 (PRD 7, F22.2; TECH 9.5). */
class TgContrastTest {
    private val scheme = tgDarkColorScheme()

    /** Relativna luminansa po WCAG 2.x (sRGB). */
    private fun luminance(c: Color): Double {
        fun lin(v: Float): Double {
            val x = v.toDouble()
            return if (x <= 0.03928) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    }

    /** Providne boje se prvo slažu preko pozadine, kao što ih vidi korisnik. */
    private fun contrast(
        text: Color,
        background: Color,
        under: Color = scheme.background,
    ): Double {
        val bg = background.compositeOver(under)
        val fg = text.compositeOver(bg)
        val l1 = luminance(fg)
        val l2 = luminance(bg)
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private fun assertAa(
        name: String,
        text: Color,
        background: Color,
    ) {
        val ratio = contrast(text, background)
        assertTrue(ratio >= 4.5, "$name: kontrast ${"%.2f".format(ratio)} < 4.5")
    }

    @Test
    fun `parovi iz tiketa imaju kontrast najmanje 4,5`() {
        assertAa("onBackground / background", scheme.onBackground, scheme.background)
        assertAa("onSurfaceVariant / surface", scheme.onSurfaceVariant, scheme.surface)
        assertAa("primaryEmphasis / background", TgDarkColors.primaryEmphasis, scheme.background)
        assertAa("onPrimary / primary", scheme.onPrimary, scheme.primary)
    }

    @Test
    fun `ostali tekstualni parovi imaju kontrast najmanje 4,5`() {
        // Tekst na karticama, sheet-ovima i pressed/selected stanju
        assertAa("onSurface / card", scheme.onSurface, scheme.surfaceContainer)
        assertAa("onSurface / popover", scheme.onSurface, scheme.surfaceContainerHigh)
        assertAa("onSurface / accent", scheme.onSurface, scheme.surfaceContainerHighest)
        assertAa("onSurfaceVariant / card", scheme.onSurfaceVariant, scheme.surfaceContainer)
        assertAa("onSurfaceVariant / muted", scheme.onSurfaceVariant, scheme.surfaceVariant)
        assertAa("primaryEmphasis / card", TgDarkColors.primaryEmphasis, scheme.surfaceContainer)
        assertAa("onSecondaryContainer / secondary", scheme.onSecondaryContainer, scheme.secondaryContainer)
        assertAa("error / background", scheme.error, scheme.background)
        assertAa("error / card", scheme.error, scheme.surfaceContainer)
        assertAa("onError / error", scheme.onError, scheme.error)
        assertAa("onErrorContainer / errorContainer", scheme.onErrorContainer, scheme.errorContainer)
        assertAa("warning / background", TgDarkColors.warning, scheme.background)
        assertAa("warning / card", TgDarkColors.warning, scheme.surfaceContainer)
        assertAa(
            "onWarningContainer / warningContainer",
            TgDarkColors.onWarningContainer,
            TgDarkColors.warningContainer,
        )
        assertAa("onTertiary / tertiary", scheme.onTertiary, scheme.tertiary)
        assertAa("inverseOnSurface / inverseSurface", scheme.inverseOnSurface, scheme.inverseSurface)
    }

    @Test
    fun `primary kao tekst na tamnoj pozadini nema kontrast (zato primaryEmphasis, D88)`() {
        val ratio = contrast(scheme.primary, scheme.background)
        assertTrue(ratio < 4.5, "primary na background bi imao ${"%.2f".format(ratio)}; D88 više ne važi")
    }
}
