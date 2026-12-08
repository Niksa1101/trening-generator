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
    fun `boje prate tokene redizajna D234`() {
        assertColor(0xFF0F0E0D, scheme.background, "background")
        assertColor(0xFF0F0E0D, scheme.surface, "surface")
        assertColor(0xFFF5F3EF, scheme.onBackground, "onBackground")
        assertColor(0xFFF5F3EF, scheme.onSurface, "onSurface")
        assertColor(0xFF1A1917, scheme.surfaceContainer, "surface1")
        assertColor(0xFF1A1917, scheme.surfaceContainerLow, "surface1 low")
        assertColor(0xFF24221F, scheme.surfaceContainerHigh, "surface2")
        assertColor(0xFF2E2B27, scheme.surfaceContainerHighest, "surface3")
        assertColor(0xFF22C55E, scheme.primary, "primary")
        assertColor(0xFF04210F, scheme.onPrimary, "onPrimary")
        assertColor(0xFF2E2B27, scheme.secondaryContainer, "secondary")
        assertColor(0xFFF5F3EF, scheme.onSecondaryContainer, "onSecondaryContainer")
        assertColor(0xFF2E2B27, scheme.surfaceVariant, "muted")
        assertColor(0xFFB5B0A8, scheme.onSurfaceVariant, "textSecondary")
        assertColor(0xFFFF7A70, scheme.error, "danger")
        assertColor(0xFF2B0603, scheme.onError, "onDanger")
        assertColor(0xFF391B18, scheme.errorContainer, "dangerContainer")
        assertColor(0xFFFFB4AC, scheme.onErrorContainer, "onDangerContainer")
        assertAlpha(0.20f, scheme.outline, "outlineStrong")
        assertAlpha(0.08f, scheme.outlineVariant, "outline")
    }

    @Test
    fun `prosireni tokeni prate mockup`() {
        val tg = TgDarkColors
        assertColor(0xFF22C55E, tg.primaryEmphasis, "primaryEmphasis")
        assertColor(0xFF7DC4FF, tg.ring, "focusRing")
        assertEquals(0.5f, tg.ringFocus.alpha, 0.005f)
        assertColor(0xFFF5B942, tg.warning, "warning")
        assertColor(0xFF382C12, tg.warningContainer, "warningContainer")
        assertColor(0xFFF8D58B, tg.onWarningContainer, "onWarningContainer")
        assertColor(0xFF22C55E, tg.statusDone, "statusDone")
        assertColor(0xFF04210F, tg.onStatusDone, "onStatusDone")
        assertColor(0xFFF5B942, tg.statusPartial, "statusPartial")
        assertColor(0xFF2A1B00, tg.onStatusPartial, "onStatusPartial")
        assertColor(0xFFFF7A70, tg.statusMissed, "statusMissed")
        assertColor(0xFF2B0603, tg.onStatusMissed, "onStatusMissed")
        assertColor(0xFF7DC4FF, tg.statusToday, "statusToday")
        assertColor(0xFF04182B, tg.onStatusToday, "onStatusToday")
        assertColor(0xFFD3CCC0, tg.statusPlanned, "statusPlanned")
        assertColor(0xFF9E988F, tg.statusRest, "statusRest")
        assertColor(0xFFBFA9F7, tg.statusProvisional, "statusProvisional")
        assertColor(0xFF1A0F38, tg.onStatusProvisional, "onStatusProvisional")
        assertColor(0xFF382C12, tg.changedContainer, "changedContainer")
        assertColor(0xFFF8D58B, tg.onChangedContainer, "onChangedContainer")
        assertColor(0xFF7DC4FF, tg.chartLine, "chartLine")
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
        assertEquals(16.dp, TgRadius.card)
        assertEquals(24.dp, TgRadius.sheet)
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
        assertEquals(12.dp, s.gutter)
        assertEquals(48.dp, s.touchTarget)
        assertEquals(56.dp, s.primaryAction)
        assertEquals(72.dp, s.setSquare)
    }

    @Test
    fun `velicine i fontovi prate TECH 9-3`() {
        val t = tgTypography()
        assertEquals(24.sp, t.headlineMedium.fontSize)
        assertEquals(24.sp, t.headlineSmall.fontSize)
        assertEquals(22.sp, t.titleLarge.fontSize)
        assertEquals(18.sp, t.titleMedium.fontSize)
        assertEquals(16.sp, t.bodyLarge.fontSize)
        assertEquals(16.sp, t.bodyMedium.fontSize)
        assertEquals(16.sp, t.labelLarge.fontSize)
        assertEquals(13.sp, t.bodySmall.fontSize)
        assertEquals(13.sp, t.labelMedium.fontSize)
        assertEquals(13.sp, t.labelSmall.fontSize)
        assertEquals(FontWeight.Medium, t.labelLarge.fontWeight)
        assertEquals(64.sp, t.displayLarge.fontSize)
        assertEquals(28.sp, TgTypeScaleDefault.dose.fontSize)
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
