package dev.trening.app.timer.logic

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.TestCode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

// Port web/tests/timer/rest.test.ts.

private fun meta(vararg entries: Pair<String, JsonElement>) = JsonObject(mapOf(*entries))

private fun ints(vararg v: Int) = JsonArray(v.map { JsonPrimitive(it) })

private fun block(
    kind: BlockKind = BlockKind.RAVNE,
    restKind: RestKind = RestKind.FIKSNA,
    restSec: Int? = null,
    restPerRepSec: Int? = null,
    emomIntervalSec: Int? = null,
    sets: Int? = 5,
    meta: JsonObject = JsonObject(emptyMap()),
) = RestBlock(kind, restKind, restSec, restPerRepSec, emomIntervalSec, sets, meta)

class RestTest {
    @Test
    fun `fiksna odbrojava trajanje iz plana, opseg nosi gornju granicu`() {
        assertEquals(
            RestPlan.Countdown(300, null, upTo = false),
            restPlan(block(restSec = 300), setIndex = 0, reps = 27),
        )
        assertEquals(
            RestPlan.Countdown(120, 150, upTo = false),
            restPlan(block(restSec = 120, meta = meta("restMaxSec" to JsonPrimitive(150))), 0, 10),
        )
    }

    @Test
    fun `Do X odbrojava do X`() {
        assertEquals(
            RestPlan.Countdown(90, null, upTo = true),
            restPlan(block(restKind = RestKind.DO, restSec = 90), 1, 5),
        )
    }

    @Test
    fun `min meri proteklo vreme`() {
        assertEquals(RestPlan.Stopwatch, restPlan(block(restKind = RestKind.MINIMALNA), 0, 1))
    }

    @Test
    fun `po ponavljanju je ponavljanja puta s po pon plus dodatak grupe talasa`() {
        val talas =
            block(
                kind = BlockKind.TALAS,
                restKind = RestKind.PO_PONAVLJANJU,
                restPerRepSec = 5,
                meta = meta("groups" to ints(5, 4, 3), "restExtraSec" to ints(30, 30, 60)),
            )
        // serija 0 je u grupi 0: 12 x 5 + 30
        assertEquals(90, (restPlan(talas, 0, 12) as RestPlan.Countdown).sec)
        // serija 9 je u grupi 2 (5 + 4 = 9): 18 x 5 + 60
        assertEquals(150, (restPlan(talas, 9, 18) as RestPlan.Countdown).sec)
        // stvarni broj menja pauzu
        assertEquals(80, (restPlan(talas, 0, 10) as RestPlan.Countdown).sec)
    }

    @Test
    fun `po ponavljanju sa jednim dodatkom i bez broja koristi groupRestSec`() {
        val b =
            block(
                restKind = RestKind.PO_PONAVLJANJU,
                restPerRepSec = 5,
                meta =
                    meta(
                        "restExtraSec" to JsonPrimitive(15),
                        "groups" to ints(2, 2),
                        "groupRestSec" to ints(75, 65),
                    ),
            )
        assertEquals(65, (restPlan(b, 0, 10) as RestPlan.Countdown).sec)
        assertEquals(65, (restPlan(b, 3, null) as RestPlan.Countdown).sec)
        assertEquals(75, (restPlan(b, 0, null) as RestPlan.Countdown).sec)
    }

    @Test
    fun `emom, active rest i nema bez automatske pauze`() {
        assertNull(restPlan(block(restKind = RestKind.EMOM, emomIntervalSec = 40), 0, 5))
        assertNull(restPlan(block(restKind = RestKind.NEMA), 0, 5))
        val ar = block(restKind = RestKind.ACTIVE_REST, restSec = 60)
        assertNull(restPlan(ar, 0, 5))
        assertEquals(60, (restPlan(ar, 0, 5, manual = true) as RestPlan.Countdown).sec)
        assertFalse(RestKind.EMOM in AUTO_REST_KINDS)
        assertFalse(RestKind.ACTIVE_REST in AUTO_REST_KINDS)
        assertTrue(RestKind.PO_PONAVLJANJU in AUTO_REST_KINDS)
    }

    @Test
    fun `fiksna bez trajanja nema tajmer`() {
        assertNull(restPlan(block(restSec = null), 0, 1))
    }

    @Test
    fun `grupa po kumulativnom broju serija`() {
        val m = meta("groups" to ints(5, 4, 3, 2, 1))
        assertEquals(listOf(0, 0, 1, 1, 2, 3, 4, 4), listOf(0, 4, 5, 8, 9, 12, 14, 99).map { groupOf(m, it) })
        assertEquals(0, groupOf(JsonObject(emptyMap()), 3))
    }

    @Test
    fun `prva stavka sa semom odredjuje pauzu`() {
        assertEquals(1, perRepReferenceIndex(listOf(RestItem(), RestItem(repsScheme = listOf(12, 12)))))
        assertEquals(0, perRepReferenceIndex(listOf(RestItem())))
    }

    @Test
    fun `ROUND_BLOCK_KINDS sadrzi krug blokove`() {
        assertTrue(BlockKind.TALAS in ROUND_BLOCK_KINDS)
        assertFalse(BlockKind.RAVNE in ROUND_BLOCK_KINDS)
    }
}

class EmomTest {
    @Test
    fun `par je ceo interval, serija je interval`() {
        assertEquals(
            listOf(
                EmomInterval(listOf(0, 1), 0),
                EmomInterval(listOf(0, 1), 1),
                EmomInterval(listOf(0, 1), 2),
            ),
            emomIntervals(3, JsonObject(emptyMap()), 2),
        )
    }

    @Test
    fun `rotacija smenjuje vezbe, krugovi puta vezbe intervala`() {
        val iv = emomIntervals(2, meta("rotate" to JsonPrimitive(true)), 4)
        assertEquals(8, iv.size)
        assertEquals(EmomInterval(listOf(0), 0), iv[0])
        assertEquals(EmomInterval(listOf(3), 0), iv[3])
        assertEquals(EmomInterval(listOf(0), 1), iv[4])
        assertEquals(EmomInterval(listOf(3), 1), iv[7])
    }

    @Test
    fun `prazan blok nema intervala`() {
        assertTrue(emomIntervals(null, JsonObject(emptyMap()), 2).isEmpty())
        assertTrue(emomIntervals(4, JsonObject(emptyMap()), 0).isEmpty())
    }

    @Test
    fun `kruzni EMOM je svaka vezba na svoj minut, krug r je set index r`() {
        val m = meta("circuit" to JsonPrimitive(true))
        assertTrue(emomOneExercisePerInterval(m))
        assertFalse(emomOneExercisePerInterval(JsonObject(emptyMap())))
        val iv = emomIntervals(5, m, 8)
        assertEquals(40, iv.size)
        assertEquals(EmomInterval(listOf(0), 0), iv[0])
        assertEquals(EmomInterval(listOf(1), 1), iv[9])
        assertEquals(EmomInterval(listOf(7), 4), iv[39])
        assertEquals("Krug 2 / 5 · vežba 2 / 8", emomProgressLabel(9, 40, 8))
        assertEquals("Krug 4 / 15", emomProgressLabel(3, 15, 1))
    }

    @Test
    fun `startEmom pravi intervale i sat sa brojem krugova`() {
        val now = Moment(1_000, 1_000_000)
        val b = block(kind = BlockKind.EMOM, restKind = RestKind.EMOM, emomIntervalSec = 40, sets = 3)
        val st = startEmom("t1", 7, 9, "EMOM", b, listOf(11L, 12L), listOf("Zgib 8", "Sklek 12"), now)
        assertEquals(3, st?.intervals?.size)
        assertEquals("Zgib 8 + Sklek 12", st?.intervals?.get(0)?.label)
        assertEquals(listOf(EmomSet(11, 2), EmomSet(12, 2)), st?.intervals?.get(2)?.sets)
        assertEquals(ClockMode.Interval(40_000, 3), st?.clock?.mode)
        // nastavak od drugog intervala
        val resumed =
            startEmom("t1", 7, 9, "EMOM", b, listOf(11L, 12L), listOf("Zgib 8", "Sklek 12"), now, fromInterval = 1)
        assertEquals(2, resumed?.intervals?.size)
        assertEquals(1, resumed?.offset)
        assertEquals(3, resumed?.total)
        // bez intervala u planu nema EMOM-a
        assertNull(startEmom("t1", 7, 9, "EMOM", block(sets = 3), listOf(11L), listOf("Zgib"), now))
    }
}

class BeepTestTest {
    @Test
    fun `intervali Z 60s, S 30s, P 45s`() {
        assertEquals(60, BeepTest.intervalSec(TestCode.BEEP_Z))
        assertEquals(30, BeepTest.intervalSec(TestCode.BEEP_S))
        assertEquals(45, BeepTest.intervalSec(TestCode.BEEP_P))
        assertNull(BeepTest.intervalSec(TestCode.Z))
        assertFalse(BeepTest.isBeepCode(TestCode.AZ))
    }

    @Test
    fun `nivo n trazi n ponavljanja, rezultat je poslednji zavrseni nivo`() {
        assertEquals(1, BeepTest.level(0))
        assertEquals(7, BeepTest.level(6))
        // prekid tokom nivoa 7 (6 zavrsenih intervala) daje 6
        assertEquals(6, BeepTest.result(6))
        // prekid na prvom nivou daje 0
        assertEquals(0, BeepTest.result(0))
        assertEquals(0, BeepTest.result(-1))
    }

    @Test
    fun `nisam stigao zapisuje poslednji zavrseni nivo iz sata`() {
        val now = Moment(10_000, 1_000_000)
        val clock = requireNotNull(BeepTest.clock(TestCode.BEEP_S, now))
        // 6 punih intervala od 30 s plus 12 s u sedmom
        val at = 10_000L + 6 * 30_000 + 12_000
        assertEquals(6, BeepTest.resultAt(clock, at))
        assertEquals(7, BeepTest.level(clockState(clock, at).completedRounds))
        assertNull(BeepTest.clock(TestCode.Z, now))
    }

    @Test
    fun `signali beep testa sviraju na pocetku svakog nivoa`() {
        val now = Moment(0, 0)
        val clock = requireNotNull(BeepTest.clock(TestCode.BEEP_P, now))
        val cues = upcomingCues(clock, 0, 100_000)
        assertEquals(
            listOf("r0", "r1-t3", "r1-t2", "r1-t1", "r1", "r2-t3", "r2-t2", "r2-t1", "r2"),
            cues.map { it.key },
        )
        assertEquals(45_000L, cues.first { it.key == "r1" }.atElapsed)
    }
}
