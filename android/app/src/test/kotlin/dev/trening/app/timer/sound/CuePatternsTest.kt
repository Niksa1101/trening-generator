package dev.trening.app.timer.sound

import dev.trening.app.timer.logic.CueTone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CuePatternsTest {
    @Test
    fun `svaki signal ima svoj zvuk`() {
        assertEquals(Beep.SHORT, beepFor(CueTone.TICK))
        assertEquals(Beep.LONG, beepFor(CueTone.START))
        assertEquals(Beep.TRIPLE, beepFor(CueTone.END))
        assertEquals(
            3,
            Beep.entries
                .map { it.resId }
                .toSet()
                .size,
        )
    }

    @Test
    fun `talasi vibracije pocinju pauzom a trajanja i jacine se poklapaju`() {
        CueTone.entries.forEach { tone ->
            val pattern = vibrationFor(tone)
            assertEquals(pattern.timingsMs.size, pattern.amplitudes.size, tone.name)
            assertEquals(0L, pattern.timingsMs.first(), tone.name)
            assertTrue(pattern.amplitudes.all { it in 0..255 }, tone.name)
            assertTrue(pattern.amplitudes.any { it > 0 }, tone.name)
        }
    }

    @Test
    fun `kraj vibrira tri puta a pocetak jednom`() {
        assertEquals(3, vibrationFor(CueTone.END).amplitudes.count { it > 0 })
        assertEquals(1, vibrationFor(CueTone.START).amplitudes.count { it > 0 })
        assertEquals(1, vibrationFor(CueTone.TICK).amplitudes.count { it > 0 })
    }
}
