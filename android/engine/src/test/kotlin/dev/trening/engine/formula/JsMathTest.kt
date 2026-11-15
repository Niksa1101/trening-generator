package dev.trening.engine.formula

import io.kotest.property.Arb
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import kotlin.math.floor

class JsMathTest {
    @Test
    fun `jsRound je JS Math round (polovina nagore, negativni)`() {
        // Vrednosti koje daje JS Math.round.
        val cases =
            mapOf(
                0.0 to 0.0,
                0.4 to 0.0,
                0.5 to 1.0,
                1.5 to 2.0,
                2.5 to 3.0,
                2.6 to 3.0,
                -0.4 to 0.0,
                -0.5 to 0.0,
                -0.6 to -1.0,
                -1.5 to -1.0,
                -2.5 to -2.0,
                -2.6 to -3.0,
                -3.5 to -3.0,
                27.000000000000004 to 27.0,
                1e21 to 1e21,
                4503599627370497.0 to 4503599627370497.0,
                0.49999999999999994 to 0.0,
                -0.49999999999999994 to 0.0,
            )
        for ((x, expected) in cases) assertEquals(expected, jsRound(x) + 0.0, "jsRound($x)")
        assertTrue(jsRound(Double.NaN).isNaN())
        assertEquals(Double.POSITIVE_INFINITY, jsRound(Double.POSITIVE_INFINITY))
        assertEquals(Double.NEGATIVE_INFINITY, jsRound(Double.NEGATIVE_INFINITY))
    }

    @Test
    fun `jsRound nije half-even (kotlin math round bi dao 2 za 2_5 i 0 za 0_5)`() {
        assertEquals(3, jsRoundInt(2.5))
        assertEquals(1, jsRoundInt(0.5))
        assertEquals(-2, jsRoundInt(-2.5))
    }

    @Test
    @Tag("property")
    fun `jsRound se poklapa sa floor(x + 0_5) osim na rubnim slucajevima`() {
        runBlocking {
            checkAll(Arb.double(-1e6, 1e6)) { x ->
                val naive = floor(x + 0.5)
                // x + 0.5 moze da zaokruzi nagore kod velikih frakcija; JS i jsRound to ne rade.
                assertTrue(jsRound(x) == naive || x - floor(x) > 0.4999999)
            }
            checkAll(Arb.int(-1000..1000)) { n -> assertEquals(n.toDouble(), jsRound(n.toDouble())) }
        }
    }

    @Test
    fun `normalize, ceilSafe i roundPct uklanjaju float sum`() {
        assertEquals(27.0, normalize(27.000000000000004))
        assertEquals(27, ceilSafe(0.6 * 45))
        assertEquals(28, ceilSafe(27.1))
        assertEquals(0.13, roundPct(0.128))
        assertEquals(0.0, normalize(0.0))
    }
}
