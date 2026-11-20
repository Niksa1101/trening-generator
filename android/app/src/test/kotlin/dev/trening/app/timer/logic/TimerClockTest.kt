package dev.trening.app.timer.logic

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

// Port web/tests/timer/clock.test.ts. T0 = pocetak u monotonom satu (elapsedRealtime), wall = T0 + WALL_OFFSET.
private const val T0 = 5_000_000L
private const val WALL = 1_700_000_000_000L

private fun moment(elapsed: Long) = Moment(elapsed, WALL + (elapsed - T0))

private fun countdown(durationMs: Long) = TimerClock.countdown(moment(T0), durationMs)

private fun interval(
    intervalMs: Long,
    rounds: Int?,
    delayMs: Long = 0,
) = TimerClock.interval(moment(T0), intervalMs, rounds, delayMs)

class TimerClockTest {
    @Nested
    inner class Odbrojavanje {
        private val c = countdown(90_000)

        @Test
        fun `racuna preostalo iz monotonog sata`() {
            val s = clockState(c, T0 + 30_000)
            assertEquals(60_000L, s.remainingMs)
            assertFalse(s.expired)
            assertEquals(0L, s.overtimeMs)
        }

        @Test
        fun `posle dugog boravka u pozadini odmah zna da je isteklo`() {
            val s = clockState(c, T0 + 10 * 60_000)
            assertTrue(s.expired)
            assertEquals(0L, s.remainingMs)
            assertEquals(10 * 60_000L - 90_000, s.overtimeMs)
        }

        @Test
        fun `tacno na kraju je isteklo`() {
            assertTrue(clockState(c, T0 + 90_000).expired)
        }

        @Test
        fun `pauza zaustavlja vreme, nastavak oduzima trajanje pauze`() {
            val paused = pauseClock(c, moment(T0 + 20_000))
            assertEquals(70_000L, clockState(paused, T0 + 80_000).remainingMs)
            val resumed = resumeClock(paused, moment(T0 + 80_000))
            assertEquals(60_000L, resumed.pausedMs)
            assertEquals(60_000L, clockState(resumed, T0 + 90_000).remainingMs)
        }

        @Test
        fun `dupla pauza i nastavak bez pauze ne menjaju sat`() {
            assertEquals(c, resumeClock(c, moment(T0 + 5_000)))
            val paused = pauseClock(c, moment(T0 + 20_000))
            assertEquals(paused, pauseClock(paused, moment(T0 + 50_000)))
        }

        @Test
        fun `plus 15 s produzava odbrojavanje`() {
            val longer = extendClock(c, 15_000)
            assertEquals(15_000L, clockState(longer, T0 + 90_000).remainingMs)
            assertEquals(0L, (extendClock(c, -1_000_000).mode as ClockMode.Countdown).durationMs)
        }

        @Test
        fun `preskoci zavrsava odbrojavanje odmah`() {
            val skipped = skipClock(c, moment(T0 + 30_000))
            assertTrue(clockState(skipped, T0 + 30_000).expired)
            // vec isteklo: trajanje se ne produzava
            assertEquals(90_000L, (skipClock(c, moment(T0 + 200_000)).mode as ClockMode.Countdown).durationMs)
        }

        @Test
        fun `kraj odbrojavanja je start plus trajanje plus pauze`() {
            val resumed = resumeClock(pauseClock(c, moment(T0 + 20_000)), moment(T0 + 80_000))
            assertEquals(T0 + 90_000 + 60_000, countdownEndElapsed(resumed))
            assertNull(countdownEndElapsed(TimerClock.stopwatch(moment(T0))))
        }

        @Test
        fun `vreme pre starta nije negativno`() {
            assertEquals(0L, clockState(c, T0 - 5_000).elapsedMs)
        }
    }

    @Test
    fun `stoperica meri proteklo vreme bez kraja`() {
        val s = clockState(TimerClock.stopwatch(moment(T0)), T0 + 75_000)
        assertEquals(75_000L, s.elapsedMs)
        assertNull(s.remainingMs)
        assertFalse(s.expired)
    }

    @Nested
    inner class Intervali {
        private val emom = interval(40_000, 15)

        @Test
        fun `krug i preostalo u krugu`() {
            val s = clockState(emom, T0 + 100_000)
            assertEquals(2, s.round)
            assertEquals(2, s.completedRounds)
            assertEquals(20_000L, s.remainingMs)
            assertFalse(s.expired)
        }

        @Test
        fun `posle svih krugova je zavrseno i krug ne prelazi broj krugova`() {
            val s = clockState(emom, T0 + 40_000 * 15 + 5)
            assertTrue(s.expired)
            assertEquals(15, s.round)
            assertEquals(15, s.completedRounds)
            assertEquals(0L, s.remainingMs)
        }

        @Test
        fun `bez broja krugova beep test nema kraja`() {
            val s = clockState(interval(30_000, null), T0 + 30_000 * 40 + 1)
            assertFalse(s.expired)
            assertEquals(40, s.round)
        }
    }

    @Nested
    inner class Signali {
        private fun keys(cues: List<Cue>) = cues.map { it.key }

        @Test
        fun `odbrojavanje je 3-2-1 i kraj u prozoru`() {
            val c = countdown(10_000)
            val cues = upcomingCues(c, T0, 60_000)
            assertEquals(
                listOf(
                    Triple("end-t3", 7_000L, CueTone.TICK),
                    Triple("end-t2", 8_000L, CueTone.TICK),
                    Triple("end-t1", 9_000L, CueTone.TICK),
                    Triple("end", 10_000L, CueTone.END),
                ),
                cues.map { Triple(it.key, it.atElapsed - T0, it.tone) },
            )
            // vec prosli signali se ne vracaju
            assertEquals(listOf("end-t1", "end"), keys(upcomingCues(c, T0 + 8_500, 60_000)))
        }

        @Test
        fun `interval je pocetak svakog intervala, 3-2-1 i zavrsni signal`() {
            val cues = upcomingCues(interval(10_000, 2), T0, 60_000)
            assertEquals(
                listOf("r0", "r1-t3", "r1-t2", "r1-t1", "r1", "r2-t3", "r2-t2", "r2-t1", "r2"),
                keys(cues),
            )
            assertEquals(CueTone.START, cues.first { it.key == "r1" }.tone)
            assertEquals(CueTone.END, cues.first { it.key == "r2" }.tone)
        }

        @Test
        fun `horizont ogranicava broj signala`() {
            val c = interval(30_000, null)
            val cues = upcomingCues(c, T0 + 1_000, 40_000)
            assertTrue(cues.all { it.atElapsed in (T0 + 1_000)..(T0 + 41_000) })
            assertEquals(listOf("r1-t3", "r1-t2", "r1-t1", "r1"), keys(cues))
        }

        @Test
        fun `pauziran tajmer i stoperica nemaju signale`() {
            val paused = pauseClock(countdown(10_000), moment(T0 + 1_000))
            assertTrue(upcomingCues(paused, T0 + 2_000, 60_000).isEmpty())
            assertTrue(upcomingCues(TimerClock.stopwatch(moment(T0)), T0, 60_000).isEmpty())
        }

        @Test
        fun `isti niz now daje iste signale`() {
            val c = interval(60_000, 3)
            val run = { (0..200).step(7).map { upcomingCues(c, T0 + it * 1_000L, 10_000).map(Cue::key) } }
            assertEquals(run(), run())
        }

        @Test
        fun `signali se pomeraju za pauzu`() {
            val resumed = resumeClock(pauseClock(countdown(10_000), moment(T0 + 2_000)), moment(T0 + 12_000))
            val end = upcomingCues(resumed, T0 + 12_000, 60_000).first { it.key == "end" }
            assertEquals(T0 + 20_000, end.atElapsed)
        }
    }

    @Test
    fun `formatClock daje minute i sekunde, odbrojavanje nagore`() {
        assertEquals("1:05", formatClock(65_000))
        assertEquals("1:00", formatClock(59_001, true))
        assertEquals("0:00", formatClock(0, true))
        assertEquals("0:00", formatClock(-3_000))
    }

    @Test
    fun `odlozen start pre starta je startsIn, prvi interval nije poceo, 3-2-1 pre pocetka`() {
        val c = TimerClock.interval(moment(T0), 60_000, rounds = null, delayMs = 5_000)
        val s = clockState(c, T0)
        assertEquals(5_000L, s.startsInMs)
        assertEquals(0L, s.elapsedMs)
        assertEquals(0, s.round)
        assertEquals(listOf("r0-t3", "r0-t2", "r0-t1", "r0"), upcomingCues(c, T0, 10_000).map { it.key })
        assertEquals(0L, clockState(c, T0 + 5_001).startsInMs)
    }
}
