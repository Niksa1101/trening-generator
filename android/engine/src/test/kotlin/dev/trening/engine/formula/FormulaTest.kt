package dev.trening.engine.formula

import dev.trening.engine.model.PyramidKind
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

/** Primeri iz Sistema 1 i 4D (TECH 10.2) i ponasanje pomocnih formula. */
class FormulaTest {
    @Test
    fun `Sistem 1_1 - Z 45`() {
        assertEquals(27, reps(0.6, 45))
        assertEquals(32, reps(0.7, 45))
        assertEquals(41, reps(0.9, 45))
    }

    @Test
    fun `Sistem 1_1 - S 86`() {
        assertEquals(35, reps(0.4, 86))
        assertEquals(18, reps(0.2, 86))
    }

    @Test
    fun `Sistem 1_3 - silazne odozdo S 58`() {
        assertEquals(listOf(30, 27, 24, 21, 18), descendingFromBottom(0.3, 0.5, 0.05, 58))
        assertEquals(5, descendingCount(0.3, 0.5, 0.05))
        // Sistem 4C: uvek 5 serija.
        assertEquals(5, descendingFromBottom(0.3, 0.7, 0.05, 58, sets = 5).size)
    }

    @Test
    fun `Sistem 4D - piramida po volumenu Z 43 sa 3_5 x MAX`() {
        assertEquals(17, pyramidPeakByVolume(3.5 * 43, PyramidKind.SILAZNA))
        assertEquals(17, pyramidPeakByVolume(3.5 * 43, PyramidKind.LESTVICA))
    }

    @Test
    fun `reps - granice`() {
        assertEquals(0, reps(0.0, 0))
        assertEquals(1, reps(0.05, 1))
        assertEquals(0, reps(0.0, 100))
        assertThrows(IllegalArgumentException::class.java) { reps(Double.NaN, 5) }
        assertThrows(IllegalArgumentException::class.java) { reps(Double.POSITIVE_INFINITY, 5) }
    }

    @Test
    fun `isPctStep - korak od 5 posto`() {
        assertTrue(isPctStep(0.35))
        assertTrue(isPctStep(0.0))
        assertTrue(isPctStep(1.05))
        assertFalse(isPctStep(0.33))
        assertFalse(isPctStep(0.128))
    }

    @Test
    fun `descendingCount i descendingFromBottom - greske`() {
        assertThrows(IllegalArgumentException::class.java) { descendingCount(0.3, 0.5, 0.0) }
        assertThrows(IllegalArgumentException::class.java) { descendingCount(0.5, 0.3, 0.05) }
        assertThrows(IllegalArgumentException::class.java) { descendingFromBottom(0.3, 0.5, 0.05, 40, sets = 0) }
    }

    @Test
    fun `pyramidScheme - oblici`() {
        assertEquals(listOf(3, 2, 1), pyramidScheme(3, PyramidKind.SILAZNA))
        assertEquals(listOf(3, 3, 2, 1), pyramidScheme(3, PyramidKind.SILAZNA, repeatPeak = true))
        assertEquals(listOf(1, 2, 3), pyramidScheme(3, PyramidKind.LESTVICA))
        assertEquals(listOf(1, 2, 3, 3), pyramidScheme(3, PyramidKind.LESTVICA, repeatPeak = true))
        assertEquals(listOf(1, 2, 3, 2, 1), pyramidScheme(3, PyramidKind.PUNA))
        assertEquals(listOf(1, 2, 3, 3, 2, 1), pyramidScheme(3, PyramidKind.PUNA, repeatPeak = true))
        assertEquals(listOf(2, 4, 6), pyramidScheme(6, PyramidKind.LESTVICA, step = 2))
        assertEquals(emptyList<Int>(), pyramidScheme(0, PyramidKind.PUNA))
        assertThrows(IllegalArgumentException::class.java) { pyramidScheme(5, PyramidKind.PUNA, step = 2) }
        assertThrows(IllegalArgumentException::class.java) { pyramidScheme(4, PyramidKind.PUNA, step = 3) }
        assertThrows(IllegalArgumentException::class.java) { pyramidScheme(-1, PyramidKind.PUNA) }
    }

    @Test
    fun `pyramidSum, schemeSum i triangular`() {
        assertEquals(6, pyramidSum(3, PyramidKind.LESTVICA))
        assertEquals(9, pyramidSum(3, PyramidKind.PUNA))
        assertEquals(12, pyramidSum(3, PyramidKind.PUNA, repeatPeak = true))
        assertEquals(10, triangular(4))
        assertEquals(0, schemeSum(emptyList()))
    }

    @Test
    fun `pyramidPeakByVolume - nula i greska`() {
        assertEquals(0, pyramidPeakByVolume(0.0, PyramidKind.SILAZNA))
        assertThrows(IllegalArgumentException::class.java) { pyramidPeakByVolume(-1.0, PyramidKind.PUNA) }
        assertThrows(IllegalArgumentException::class.java) { pyramidPeakByVolume(Double.NaN, PyramidKind.PUNA) }
    }

    @Test
    fun `ladderPeakByPercent i peakBySumPct`() {
        assertEquals(6, ladderPeakByPercent(0.55, 40))
        // MAXXING piramida 1-N-N-1 (zbir n(n+1)), 75% P 40 -> cilj 30 -> n = 5.
        assertEquals(5, peakBySumPct(0.75, 40, PyramidKind.PUNA, repeatPeak = true))
        assertEquals(0, peakBySumPct(0.0, 40))
    }

    @Test
    fun `scaleScheme, expandGroups i restPerRep`() {
        assertEquals(listOf(1, 2, 3, 17), scaleScheme(listOf(2, 4, 6, 34), 0.5))
        assertThrows(IllegalArgumentException::class.java) { scaleScheme(listOf(1), -1.0) }
        assertEquals(listOf("a", "a", "b"), expandGroups(listOf(2, 1), listOf("a", "b")))
        assertThrows(IllegalArgumentException::class.java) { expandGroups(listOf(1), listOf(1, 2)) }
        assertEquals(25, restPerRep(5, 5))
        assertEquals(40, restPerRep(5, 5, 15))
    }

    @Test
    fun `myo, volumen i max jedinice`() {
        assertEquals(listOf(25, 23, 21), myoTotals(listOf(20, 18, 16), listOf(3, 2)))
        assertEquals(3.0, volumeMaxUnits(5, 0.6))
        assertEquals(2.068965517, schemeMaxUnits(listOf(30, 27, 24, 21, 18), 58))
        assertEquals(0.0, schemeMaxUnits(listOf(5), 0))
    }

    @Test
    fun `scaleSets i scalePeak - lakat V faktor`() {
        assertEquals(5, scaleSets(5, 1.0))
        assertEquals(1, scaleSets(1, 0.25))
        assertEquals(2, scaleSets(5, 0.25))
        assertEquals(3, scaleSets(5, 0.5))
        assertEquals(10.0, scalePeak(10.0, 1.0))
        assertEquals(5.0, scalePeak(20.0, 0.0625))
    }

    @Test
    @Tag("property")
    fun `reps nikad ne premasuje max za procenat do 100 posto i monotono raste`() {
        runBlocking {
            checkAll(Arb.int(0..500), Arb.int(0..20)) { max, step ->
                val p = step * 0.05
                val r = reps(p, max)
                assertTrue(r in 0..max)
                assertTrue(reps(p + 0.05, max) >= r)
            }
        }
    }
}
