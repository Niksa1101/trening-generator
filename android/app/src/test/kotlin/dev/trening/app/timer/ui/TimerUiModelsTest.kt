package dev.trening.app.timer.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.timer.logic.BeepTest
import dev.trening.app.timer.logic.BeepTimerState
import dev.trening.app.timer.logic.EmomIntervalView
import dev.trening.app.timer.logic.EmomSet
import dev.trening.app.timer.logic.EmomTimerState
import dev.trening.app.timer.logic.Moment
import dev.trening.app.timer.logic.RestTimerState
import dev.trening.app.timer.logic.RestVariant
import dev.trening.app.timer.logic.TimerClock
import dev.trening.engine.model.TestCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TimerUiModelsTest {
    private val res = ApplicationProvider.getApplicationContext<Context>().resources
    private val start = Moment(100_000, 1_700_000_100_000)

    private fun rest(
        durationMs: Long,
        note: String? = null,
        variant: RestVariant = RestVariant.REST,
        upTo: Boolean = false,
    ) = RestTimerState(
        "r",
        1,
        "Pauza",
        TimerClock.countdown(start, durationMs),
        upTo = upTo,
        variant = variant,
        note = note,
    )

    @Test
    fun `izgovoreno trajanje koristi srpske oblike`() {
        assertEquals("1 minut i 30 sekundi", spokenDuration(res, 90))
        assertEquals("2 minuta", spokenDuration(res, 120))
        assertEquals("21 minut", spokenDuration(res, 21 * 60))
        assertEquals("1 sekunda", spokenDuration(res, 1))
        assertEquals("2 sekunde", spokenDuration(res, 2))
        assertEquals("4 sekunde", spokenDuration(res, 4))
        assertEquals("5 sekundi", spokenDuration(res, 5))
        assertEquals("11 sekundi", spokenDuration(res, 11))
        assertEquals("12 sekundi", spokenDuration(res, 12))
        assertEquals("21 sekunda", spokenDuration(res, 21))
        assertEquals("1 minut i 1 sekunda", spokenDuration(res, 61))
        assertEquals("0 sekundi", spokenDuration(res, 0))
    }

    @Test
    fun `pauza odbrojava zaokruzeno nagore i javlja poslednjih 10 sekundi i kraj`() {
        val timer = rest(90_000)
        val running = restTimerUi(timer, start.elapsedMs + 20_000, res)
        assertEquals("1:10", running.time)
        assertEquals("1 minut i 10 sekundi", running.timeDescription)
        assertNull(running.event)
        assertTrue(running.countdown)
        assertFalse(running.finished)

        val last = restTimerUi(timer, start.elapsedMs + 80_500, res)
        assertEquals("0:10", last.time)
        assertEquals("last", last.event?.key)
        assertEquals("Još 10 sekundi", last.event?.text)

        val done = restTimerUi(timer, start.elapsedMs + 95_000, res)
        assertTrue(done.finished)
        assertEquals("+0:05", done.time)
        assertEquals("done", done.event?.key)
        assertEquals("Pauza završena", done.event?.text)
    }

    @Test
    fun `izdrzaj ima svoj naslov i tekst kraja a stoperica nema dugmad odbrojavanja`() {
        val hold =
            restTimerUi(
                rest(5_000, note = "Zadrži: 4 s gore", variant = RestVariant.HOLD).copy(title = ""),
                start.elapsedMs + 6_000,
                res,
            )
        assertEquals("Izdržaj", hold.title)
        assertEquals("Izdržaj završen", hold.event?.text)
        assertEquals("Zadrži: 4 s gore", hold.note)

        val stopwatch =
            restTimerUi(
                RestTimerState("s", 1, "Pauza", TimerClock.stopwatch(start)),
                start.elapsedMs + 75_000,
                res,
            )
        assertFalse(stopwatch.countdown)
        assertEquals("1:15", stopwatch.time)
        assertNull(stopwatch.event)
    }

    @Test
    fun `pauziran tajmer javlja pauzu i hint za Do Xs`() {
        val paused =
            rest(60_000, upTo = true).let {
                it.copy(
                    clock =
                        it.clock.copy(
                            pausedAtElapsed =
                                start.elapsedMs + 10_000,
                            pausedAtWall = start.wallMs + 10_000,
                        ),
                )
            }
        val ui = restTimerUi(paused, start.elapsedMs + 50_000, res)
        assertTrue(ui.paused)
        assertEquals("0:50", ui.time)
        assertEquals("paused", ui.event?.key)
        assertNotNull(ui.hint)
    }

    private fun emom(
        delayMs: Long = 0,
        offset: Int = 0,
        total: Int = 3,
        perRound: Int = 1,
        checked: Int = 0,
    ) = EmomTimerState(
        id = "e",
        dayId = 1,
        blockId = 2,
        title = "EMOM",
        clock = TimerClock.interval(start, 60_000, rounds = 3, delayMs = delayMs),
        intervals =
            listOf(
                EmomIntervalView("Zgib 8", listOf(EmomSet(1, 0))),
                EmomIntervalView("Sklek 12", listOf(EmomSet(2, 0))),
                EmomIntervalView("Zgib 8 + Sklek 12", listOf(EmomSet(1, 1), EmomSet(2, 1))),
            ),
        offset = offset,
        total = total,
        perRound = perRound,
        checked = checked,
    )

    @Test
    fun `EMOM prikazuje krug vezbu sledecu vezbu i 3-2-1`() {
        val timer = emom()
        val first = emomTimerUi(timer, start.elapsedMs + 10_000, res)
        assertEquals(EmomPhase.RUNNING, first.phase)
        assertEquals("Krug 1 od 3", first.roundLabel)
        assertEquals("Zgib 8", first.exercise)
        assertEquals("Sklek 12", first.next)
        assertEquals("0:50", first.time)
        assertNull(first.cueSeconds)
        assertEquals("r0", first.event?.key)

        val second = emomTimerUi(timer, start.elapsedMs + 118_000, res)
        assertEquals("Krug 2 od 3", second.roundLabel)
        assertEquals("Sklek 12", second.exercise)
        assertEquals(2, second.cueSeconds)
        assertEquals("Novi interval za 2 s", second.cueLabel)
        assertEquals("r1", second.event?.key)

        val last = emomTimerUi(timer, start.elapsedMs + 175_000, res)
        assertEquals("Zgib 8 + Sklek 12", last.exercise)
        assertNull(last.next)

        val done = emomTimerUi(timer, start.elapsedMs + 181_000, res)
        assertEquals(EmomPhase.FINISHED, done.phase)
        assertEquals("done", done.event?.key)
        assertEquals("0:00", done.time)
    }

    @Test
    fun `EMOM priprema pokazuje prvu vezbu pre starta`() {
        val ui = emomTimerUi(emom(delayMs = 10_000), start.elapsedMs + 4_000, res)
        assertEquals(EmomPhase.PREPARING, ui.phase)
        assertEquals("0:06", ui.time)
        assertEquals("Zgib 8", ui.exercise)
        assertNull(ui.event)
        assertNull(ui.next)

        val cue = emomTimerUi(emom(delayMs = 10_000), start.elapsedMs + 7_500, res)
        assertEquals(3, cue.cueSeconds)
    }

    @Test
    fun `EMOM od sredine bloka i rotacija broje krugove bloka`() {
        val resumed = emomTimerUi(emom(offset = 4, total = 9, perRound = 3), start.elapsedMs + 70_000, res)
        // Interval 5 (indeks bloka 4 + 1) pripada krugu 2 od 3 kad se po krugu menjaju tri vezbe.
        assertEquals("Krug 2 od 3", resumed.roundLabel)
        assertEquals("Čekirano 0 od 3", resumed.checkedLabel)
    }

    private fun beep(delayMs: Long = 0) =
        BeepTimerState("b", 1, "", requireNotNull(BeepTest.clock(TestCode.BEEP_Z, start, delayMs)), TestCode.BEEP_Z)

    @Test
    fun `beep test prikazuje nivo i poslednji zavrseni nivo`() {
        val timer = beep()
        val level1 = beepTestUi(timer, start.elapsedMs + 5_000, res)
        assertEquals(1, level1.level)
        assertEquals(0, level1.completedLevel)
        assertEquals("Nivo 1", level1.levelLabel)
        assertEquals("Traži se 1 ponavljanje", level1.repsLabel)
        assertEquals("0:55", level1.time)

        val level4 = beepTestUi(timer, start.elapsedMs + 3 * 60_000 + 20_000, res)
        assertEquals(4, level4.level)
        assertEquals(3, level4.completedLevel)
        assertEquals("Traži se 4 ponavljanja", level4.repsLabel)
        assertEquals("l4", level4.event?.key)
        assertEquals("Beep test", level4.title)

        val cue = beepTestUi(timer, start.elapsedMs + 59_000, res)
        assertEquals(1, cue.cueSeconds)
    }

    @Test
    fun `beep test u pripremi nema nivo ni rezultat`() {
        val ui = beepTestUi(beep(delayMs = 10_000), start.elapsedMs + 2_000, res)
        assertTrue(ui.preparing)
        assertEquals(0, ui.completedLevel)
        assertEquals("0:08", ui.time)
        assertNull(ui.event)
    }
}
