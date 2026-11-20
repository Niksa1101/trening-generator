package dev.trening.app.timer.logic

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.RestKind
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private fun meta(vararg entries: Pair<String, JsonElement>) = JsonObject(mapOf(*entries))

private fun block(
    kind: BlockKind = BlockKind.RAVNE,
    restKind: RestKind = RestKind.FIKSNA,
    restSec: Int? = null,
    sets: Int? = 5,
    meta: JsonObject = JsonObject(emptyMap()),
) = RestBlock(kind, restKind, restSec = restSec, sets = sets, meta = meta)

private val holds =
    meta(
        "holds" to
            JsonObject(
                mapOf("code" to JsonPrimitive("TH"), "sec" to JsonPrimitive(5), "position" to JsonPrimitive("gore")),
            ),
    )

/** afterSet, MAXXING tajmeri (D70) i prelazi na dogadjaje serije. */
class AfterSetTest {
    private val thBh = block(BlockKind.TH_BH, restSec = 180, sets = 3, meta = holds)
    private val parts = RestItem(repsScheme = listOf(4, 3, 2))

    @Test
    fun `TH BH daje izdrzaj izmedju delova i pauzu bloka posle poslednjeg dela`() {
        assertEquals(HoldSpec("TH", 5, "gore"), holdsOf(thBh.meta))
        assertEquals(AfterSet.Hold(5, "Izdržaj TH 5s (gore)", "Sledeći deo: 3"), afterSet(thBh, parts, 0))
        assertEquals("Sledeći deo: 2", (afterSet(thBh, parts, 1) as AfterSet.Hold).next)
        assertEquals(AfterSet.Rest, afterSet(thBh, parts, 2))
        // druga serija: delovi 3, 4, 5
        assertTrue(afterSet(thBh, parts, 3) is AfterSet.Hold)
        assertEquals(AfterSet.Rest, afterSet(thBh, parts, 5))
        assertEquals(180, (restPlan(thBh, 2, 2) as RestPlan.Countdown).sec)
        assertEquals("TH 5s između delova", restNote(thBh.meta))
    }

    @Test
    fun `penalty serija nema tajmer, serija glavne vezbe ima pauzu`() {
        val pen =
            block(
                BlockKind.PENALTY,
                restSec = 120,
                meta = meta("penalty" to JsonObject(mapOf("position" to JsonPrimitive(1)))),
            )
        assertEquals(AfterSet.Rest, afterSet(pen, RestItem(repsScheme = listOf(27, 23, 19, 15)), 0))
        assertEquals(120, (restPlan(pen, 0, 27) as RestPlan.Countdown).sec)
        assertEquals(AfterSet.None, afterSet(pen, RestItem(optional = true), 0))
    }

    @Test
    fun `EMOM i active rest nemaju automatsku pauzu`() {
        assertEquals(AfterSet.None, afterSet(block(BlockKind.EMOM, RestKind.EMOM), RestItem(), 0))
        assertEquals(AfterSet.None, afterSet(block(BlockKind.LADDER, RestKind.ACTIVE_REST), parts, 0))
    }

    @Test
    fun `piramida ima rucnu stopericu i napomenu izdrzaja`() {
        val pyr = block(BlockKind.LADDER, RestKind.ACTIVE_REST, meta = meta("hold" to JsonPrimitive("4s gore")))
        assertNull(restPlan(pyr, 0, 1))
        assertEquals(RestPlan.Stopwatch, restPlan(pyr, 0, 1, manual = true))
        assertEquals("Zadržaj: 4s gore", restNote(pyr.meta))
        assertNull(restNote(JsonObject(emptyMap())))
    }

    private val now = Moment(100_000, 1_700_000_100_000)

    @Test
    fun `cekiranje serije pokrece pauzu bloka`() {
        val b = block(restSec = 90)
        val t = onSetChecked(null, b, RestItem(), 0, reps = 12, id = "a", dayId = 3, title = "Ravne", now = now)
        val rest = t as RestTimerState
        assertEquals(ClockMode.Countdown(90_000), rest.clock.mode)
        assertEquals(RestVariant.REST, rest.variant)
        assertEquals(now.elapsedMs, rest.clock.startElapsed)
    }

    @Test
    fun `cekiranje dela TH BH pokrece izdrzaj sa napomenom`() {
        val t = onSetChecked(null, thBh, parts, 0, 4, "a", 3, "TH/BH", now) as RestTimerState
        assertEquals(RestVariant.HOLD, t.variant)
        assertEquals("Izdržaj TH 5s (gore)", t.title)
        assertEquals("Sledeći deo: 3", t.note)
        assertEquals(ClockMode.Countdown(5_000), t.clock.mode)
    }

    @Test
    fun `penalty serija i EMOM ne diraju tajmer koji radi`() {
        val running = onSetChecked(null, block(restSec = 90), RestItem(), 0, 12, "a", 3, "Ravne", now)
        assertSame(
            running,
            onSetChecked(
                running,
                block(BlockKind.PENALTY, restSec = 120),
                RestItem(optional = true),
                0,
                1,
                "b",
                3,
                "P",
                now,
            ),
        )
        assertSame(
            running,
            onSetChecked(running, block(BlockKind.EMOM, RestKind.EMOM), RestItem(), 0, 5, "c", 3, "E", now),
        )
    }

    @Test
    fun `izmena rezultata ne resetuje tajmer koji radi`() {
        val running = onSetChecked(null, block(restSec = 90), RestItem(), 0, 12, "a", 3, "Ravne", now)
        val later = Moment(now.elapsedMs + 40_000, now.wallMs + 40_000)
        // izmena rezultata dolazi usred pauze: isti objekat, ostaje 50 s
        val after = onSetEdited(running)
        assertSame(running, after)
        assertEquals(50_000L, clockState(requireNotNull(after).clock, later.elapsedMs).remainingMs)
        assertNull(onSetEdited(null))
    }
}

/** Oporavak sacuvanog stanja: iz `startElapsed` i iz `startWall` posle reboot-a. */
class RestoreTest {
    private val startWall = 1_700_000_000_000L
    private val startElapsed = 3_600_000L // telefon radi sat vremena
    private val started = Moment(startElapsed, startWall)

    private fun rest(duration: Long = 90_000) =
        RestTimerState("r1", 5, "Ravne", TimerClock.countdown(started, duration), upTo = true, maxSec = 150, note = "n")

    @Test
    fun `kodek vraca isto stanje`() {
        val timer = rest()
        assertEquals(timer, ActiveTimerCodec.decode(ActiveTimerCodec.encode(timer)))
        val emom =
            EmomTimerState(
                "e1",
                5,
                9,
                "EMOM",
                TimerClock.interval(started, 40_000, 3, delayMs = 3_000),
                listOf(EmomIntervalView("Zgib 8", listOf(EmomSet(1, 0)))),
                offset = 2,
                total = 5,
                perRound = 2,
                checked = 1,
            )
        assertEquals(emom, ActiveTimerCodec.decode(ActiveTimerCodec.encode(emom)))
        val stopwatch = RestTimerState("s", 5, "Min", TimerClock.stopwatch(started))
        assertEquals(stopwatch, ActiveTimerCodec.decode(ActiveTimerCodec.encode(stopwatch)))
    }

    @Test
    fun `ostecen ili nepoznat zapis daje null`() {
        assertNull(ActiveTimerCodec.decode("nije json"))
        assertNull(ActiveTimerCodec.decode("""{"type":"nepoznat"}"""))
        assertNull(ActiveTimerCodec.restore("{}", started))
    }

    @Test
    fun `oporavak iz startElapsed kad nije bilo reboot-a`() {
        val text = ActiveTimerCodec.encode(rest())
        // 30 s kasnije, isti boot: oba sata su odmakla isto
        val now = Moment(startElapsed + 30_000, startWall + 30_000)
        assertFalse(elapsedWasReset(rest().clock, now))
        val restored = requireNotNull(ActiveTimerCodec.restore(text, now))
        assertEquals(rest(), restored)
        assertEquals(60_000L, clockState(restored.clock, now.elapsedMs).remainingMs)
    }

    @Test
    fun `oporavak iz startWall posle reboot-a`() {
        val text = ActiveTimerCodec.encode(rest())
        // 30 s kasnije, ali je telefon restartovan: elapsedRealtime krece od 12 s
        val now = Moment(12_000, startWall + 30_000)
        assertTrue(elapsedWasReset(rest().clock, now))
        val restored = requireNotNull(ActiveTimerCodec.restore(text, now))
        assertEquals(60_000L, clockState(restored.clock, now.elapsedMs).remainingMs)
        assertEquals(now.elapsedMs - 30_000, restored.clock.startElapsed)
        // dalje se racuna iz novog monotonog sata
        assertEquals(10_000L, clockState(restored.clock, now.elapsedMs + 50_000).remainingMs)
    }

    @Test
    fun `reboot sa pauziranim tajmerom cuva preostalo vreme`() {
        val paused = pauseClock(rest().clock, Moment(startElapsed + 20_000, startWall + 20_000))
        val text = ActiveTimerCodec.encode(rest().withClock(paused))
        val now = Moment(5_000, startWall + 600_000)
        val restored = requireNotNull(ActiveTimerCodec.restore(text, now))
        assertTrue(restored.clock.paused)
        assertEquals(70_000L, clockState(restored.clock, now.elapsedMs).remainingMs)
        val resumed = resumeClock(restored.clock, now)
        assertEquals(70_000L, clockState(resumed, now.elapsedMs).remainingMs)
    }

    @Test
    fun `reboot sa EMOM-om vraca tekuci krug`() {
        val emomClock = TimerClock.interval(started, 40_000, 15)
        val timer = EmomTimerState("e", 5, 9, "EMOM", emomClock, emptyList(), total = 15)
        val now = Moment(8_000, startWall + 100_000)
        val restored = requireNotNull(ActiveTimerCodec.restore(ActiveTimerCodec.encode(timer), now))
        val s = clockState(restored.clock, now.elapsedMs)
        assertEquals(2, s.round)
        assertEquals(20_000L, s.remainingMs)
    }

    @Test
    fun `zastareli tajmeri se odbacuju`() {
        val text = ActiveTimerCodec.encode(rest(90_000))
        // 90 s trajanje + vise od 10 min posle isteka
        val late = Moment(startElapsed + 90_000 + REST_STALE_MS + 1, startWall + 90_000 + REST_STALE_MS + 1)
        assertNull(ActiveTimerCodec.restore(text, late))
        val recent = Moment(startElapsed + 120_000, startWall + 120_000)
        assertNotNull(ActiveTimerCodec.restore(text, recent))
        val sw = ActiveTimerCodec.encode(RestTimerState("s", 5, "Min", TimerClock.stopwatch(started)))
        assertNull(
            ActiveTimerCodec.restore(
                sw,
                Moment(
                    startElapsed + STOPWATCH_STALE_MS + 1,
                    startWall + STOPWATCH_STALE_MS + 1,
                ),
            ),
        )
        val emom = EmomTimerState("e", 5, 9, "EMOM", TimerClock.interval(started, 40_000, 3), emptyList(), total = 3)
        val gone = Moment(startElapsed + 120_000 + REST_STALE_MS + 1, startWall + 120_000 + REST_STALE_MS + 1)
        assertNull(ActiveTimerCodec.restore(ActiveTimerCodec.encode(emom), gone))
    }

    @Test
    fun `pomeren zidni sat unazad bez reboot-a ne kvari sat`() {
        val now = Moment(startElapsed + 30_000, startWall - 3_600_000)
        assertFalse(elapsedWasReset(rest().clock, now))
        assertEquals(rest().clock, restoreClock(rest().clock, now))
    }
}
