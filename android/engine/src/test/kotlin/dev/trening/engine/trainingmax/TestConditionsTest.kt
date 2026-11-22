package dev.trening.engine.trainingmax

import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TestConditionsTest {
    private fun key(
        paused: Boolean = false,
        tempo: String? = null,
        band: String? = null,
        support: Int? = null,
    ) = testConditionsKey(TestCode.Z, TestProtocol.MAX, ExerciseCode.ZGIB, paused, tempo, band, support)

    @Test
    fun `kljuc ima fiksan oblik i verziju protokola`() {
        assertEquals("v1|Z|max|zgib|continuous|-|-|-", key())
        assertEquals(
            "v1|Z|max|zgib|paused|30X0|crvena|40",
            key(paused = true, tempo = " 30X0 ", band = " Crvena ", support = 40),
        )
    }

    @Test
    fun `guma se poredi bez velikih slova i razmaka, a druga guma menja kljuc`() {
        assertEquals(key(band = "crvena"), key(band = "  CRVENA "))
        assertNotEquals(key(band = "crvena"), key(band = "plava"))
        assertNotEquals(key(), key(band = "crvena"))
        assertEquals(key(), key(band = "   "))
    }

    @Test
    fun `oznaka gume je kratak tekst`() {
        assertNull(normalizeBandLabel(null))
        assertNull(normalizeBandLabel("   "))
        assertEquals("crvena", normalizeBandLabel("  crvena "))
        assertEquals(BAND_LABEL_MAX_LENGTH, normalizeBandLabel("x".repeat(BAND_LABEL_MAX_LENGTH + 20))?.length)
    }

    @Test
    fun `procena je ponavljanja plus RIR i nikad bez RIR-a`() {
        assertEquals(12, estimatedMax(10, 2))
        assertEquals(10, estimatedMax(10, 0))
        assertNull(estimatedMax(10, null))
    }

    @Test
    fun `uporedivost sledi protokol i kljuc`() {
        val max = TestProtocol.MAX
        assertEquals(TestComparability.NEW_REFERENCE, testComparability(null, null, max, "a"))
        assertEquals(TestComparability.NEW_REFERENCE, testComparability(TestProtocol.SUBMAKS_RIR, "a", max, "a"))
        assertEquals(TestComparability.UNKNOWN, testComparability(max, null, max, "a"))
        assertEquals(TestComparability.UNKNOWN, testComparability(max, "a", max, null))
        assertEquals(TestComparability.COMPARABLE, testComparability(max, "a", max, "a"))
        assertEquals(TestComparability.NOT_COMPARABLE, testComparability(max, "a", max, "b"))
    }
}
