package dev.trening.app.feature.evaluacija

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class EvaluacijaAttemptTest {
    @Test
    fun `uspeh vraca vrednost`() {
        assertEquals(7, runBlocking { attemptOrNull { 7 } })
    }

    @Test
    fun `greska daje null`() {
        assertNull(runBlocking { attemptOrNull<Int> { throw IllegalStateException("baza je zatvorena") } })
    }

    @Test
    fun `otkazivanje se propagira`() {
        val cancelled = CancellationException("ekran je napusten")

        val thrown =
            assertThrows(CancellationException::class.java) {
                runBlocking { attemptOrNull<Int> { throw cancelled } }
            }

        assertSame(cancelled.message, thrown.message)
    }
}
