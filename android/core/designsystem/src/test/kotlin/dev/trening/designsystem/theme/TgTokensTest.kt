package dev.trening.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Ključni tokeni prema TECH 9.1, 9.2 i 9.3 (JUnit 5, bez Android okruženja). */
class TgTokensTest {
    private val scheme = tgDarkColorScheme()

    private fun assertColor(
        expected: Long,
        actual: Color,
        name: String,
    ) = assertEquals(Color(expected), actual, name)

    private fun assertAlpha(
        expected: Float,
        actual: Color,
        name: String,
    ) {
        assertEquals(Color.White.red, actual.red, name)
        assertEquals(Color.White.green, actual.green, name)
        assertEquals(Color.White.blue, actual.blue, name)
        assertEquals(expected, actual.alpha, 0.005f, name)
    }

    @Test
    fun `boje prate shadcn tokene iz TECH 9-1`() {
        assertColor(0xFF0A0A0A, scheme.background, "background")
        assertColor(0xFF0A0A0A, scheme.surface, "surface")
        assertColor(0xFFFAFAFA, scheme.onBackground, "onBackground")
        assertColor(0xFFFAFAFA, scheme.onSurface, "onSurface")
        assertColor(0xFF171717, scheme.surfaceContainer, "card")
        assertColor(0xFF171717, scheme.surfaceContainerLow, "card low")
        assertColor(0xFF171717, scheme.surfaceContainerHigh, "popover")
        assertColor(0xFF016630, scheme.primary, "primary")
        assertColor(0xFFF0FDF4, scheme.onPrimary, "onPrimary")
        assertColor(0xFF27272A, scheme.secondaryContainer, "secondary")
        assertColor(0xFFFAFAFA, scheme.onSecondaryContainer, "onSecondaryContainer")
        assertColor(0xFF262626, scheme.surfaceVariant, "muted")
        assertColor(0xFFA1A1A1, scheme.onSurfaceVariant, "mutedForeground")
        assertColor(0xFF262626, scheme.surfaceContainerHighest, "accent")
        assertColor(0xFFFF6467, scheme.error, "destructive")
        assertColor(0xFF0A0A0A, scheme.onError, "onError")
        assertAlpha(0.15f, scheme.outline, "input")
        assertAlpha(0.10f, scheme.outlineVariant, "border")
    }

    @Test
    fun `prosireni tokeni prate TECH 9-1`() {
        val tg = TgDarkColors
        assertColor(0xFF00C950, tg.primaryEmphasis, "primaryEmphasis")
        assertColor(0xFF737373, tg.ring, "ring")
        assertEquals(0.5f, tg.ringFocus.alpha, 0.005f)
        assertColor(0xFFFFB900, tg.warning, "warning")
        assertColor(0xFFFEE685, tg.onWarningContainer, "onWarningContainer")
        assertEquals(0.10f, tg.warningContainer.alpha, 0.005f)
        assertEquals(tg.warning.red, tg.warningContainer.red)
        assertEquals(5, tg.chart.size)
        assertColor(0xFFE5E5E5, tg.chart.first(), "chart-1")
        assertColor(0xFF404040, tg.chart.last(), "chart-5")
    }

    @Test
    fun `radijusi i razmaci prate TECH 9-2`() {
        val shapes = tgShapes()
        assertEquals(8.dp, TgRadius.sm)
        assertEquals(11.dp, TgRadius.md)
        assertEquals(14.dp, TgRadius.lg)
        assertEquals(20.dp, TgRadius.xl)
        assertEquals(25.dp, TgRadius.xxl)
        // M3 skala: extraSmall 8, small 11, medium 14 (kartica, dugme), large 20, extraLarge 25
        assertEquals(
            androidx.compose.foundation.shape
                .RoundedCornerShape(TgRadius.lg),
            shapes.medium,
        )
        assertEquals(
            androidx.compose.foundation.shape
                .RoundedCornerShape(TgRadius.sm),
            shapes.extraSmall,
        )
        val s = TgSpacing()
        assertEquals(listOf(4.dp, 8.dp, 12.dp, 16.dp, 24.dp, 32.dp), listOf(s.xs, s.sm, s.md, s.lg, s.xl, s.xxl))
        assertEquals(16.dp, s.gutter)
        assertEquals(48.dp, s.touchTarget)
        assertEquals(56.dp, s.primaryAction)
    }

    @Test
    fun `velicine i fontovi prate TECH 9-3`() {
        val t = tgTypography()
        assertEquals(28.sp, t.headlineMedium.fontSize)
        assertEquals(22.sp, t.titleLarge.fontSize)
        assertEquals(18.sp, t.titleMedium.fontSize)
        assertEquals(16.sp, t.bodyLarge.fontSize)
        assertEquals(14.sp, t.bodyMedium.fontSize)
        assertEquals(14.sp, t.labelLarge.fontSize)
        assertEquals(FontWeight.Medium, t.labelLarge.fontWeight)
        assertEquals(64.sp, t.displayLarge.fontSize)
        assertEquals(20.sp, TgTypeScaleDefault.dose.fontSize)
        assertEquals(64.sp, TgTypeScaleDefault.timer.fontSize)

        assertEquals(TgFonts.heading, t.headlineMedium.fontFamily)
        assertEquals(TgFonts.heading, t.titleLarge.fontFamily)
        assertEquals(TgFonts.body, t.bodyLarge.fontFamily)
        assertEquals(TgFonts.body, t.labelLarge.fontFamily)
        assertEquals(TgFonts.mono, t.displayLarge.fontFamily)
        assertEquals(TgFonts.mono, TgTypeScaleDefault.dose.fontFamily)
        // tnum samo za brojeve (Geist Mono stilovi)
        assertEquals("tnum", t.displayLarge.fontFeatureSettings)
        assertEquals("tnum", TgTypeScaleDefault.dose.fontFeatureSettings)
        assertEquals("tnum", TgTypeScaleDefault.number.fontFeatureSettings)
    }

    @Test
    fun `sve uloge boja su zadate i nijedna nije podrazumevana M3`() {
        // M3 tamna paleta ima ljubicaste primary/tertiary podrazumevane vrednosti; nijedna ne sme da procuri.
        val m3 = androidx.compose.material3.darkColorScheme()
        val ours = scheme
        assertTrue(ours.primary != m3.primary)
        assertTrue(ours.tertiary != m3.tertiary)
        assertTrue(ours.secondary != m3.secondary)
        assertTrue(ours.surfaceTint != m3.surfaceTint)
        assertTrue(ours.errorContainer != m3.errorContainer)
        assertTrue(ours.inversePrimary != m3.inversePrimary)
    }
}
