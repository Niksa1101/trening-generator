package dev.trening.engine.elbow

import dev.trening.engine.bases.maxTable
import dev.trening.engine.blocks.expandBlock
import dev.trening.engine.formula.scalePeak
import dev.trening.engine.formula.scaleSets
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExpandContext
import dev.trening.engine.model.FixedPeak
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PctQuery
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.VolumeQuery
import dev.trening.engine.model.peak
import dev.trening.engine.testing.Golden
import dev.trening.engine.testing.Parity
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.round
import kotlin.math.sqrt

/** Modifikatori L/P faza (Sistem 13.3, F7.4): parity vektori `elbow.json` + svojstva iz `elbow.test.ts`. */
@Golden
class ElbowModifiersTest {
    private val constants: JsonObject = ElbowVectors.root.getValue("constants").jsonObject

    private fun constant(name: String): Double =
        constants
            .getValue(name)
            .jsonPrimitive.content
            .toDouble()

    @Test
    @Parity
    fun `konstante modifikatora i politike`() {
        assertEquals(constant("MAX_WEEKLY_GROWTH"), MAX_WEEKLY_GROWTH)
        assertEquals(constant("MIN_VOLUME_FACTOR"), MIN_VOLUME_FACTOR)
        assertEquals(constant("L3_TOP_LIMIT"), L3_TOP_LIMIT)
        assertEquals(constants.getValue("PULL_MIN_REST_SEC").jsonPrimitive.int, PULL_MIN_REST_SEC)
        assertEquals(constants.getValue("BAND_PULL_BELOW").jsonPrimitive.int, BAND_PULL_BELOW)
        assertEquals(constants.getValue("ELBOW_DELOAD_PHASE").jsonPrimitive.content, ELBOW_DELOAD_PHASE.code)
        assertEquals(constants.getValue("EMOM_ONLY_UNTIL").jsonPrimitive.content, EMOM_ONLY_UNTIL.code)
    }

    @TestFactory
    @Parity
    fun exerciseVolumeVectors() =
        ElbowVectors.run("exerciseVolume") { i ->
            val from = i["substitutedFrom"]?.let(ElbowTestSupport::exercise)
            val elbow = ElbowTestSupport.elbow(i.getValue("elbow"))
            ElbowTestSupport.number(exerciseVolume(elbow, ElbowTestSupport.exercise(i.getValue("exercise")), from))
        }

    @TestFactory
    @Parity
    fun capForVectors() =
        ElbowVectors.run("capFor") { i ->
            val env = ElbowTestSupport.env(i.getValue("env"))
            ElbowTestSupport.number(capFor(env, ElbowTestSupport.exercise(i.getValue("exercise"))))
        }

    @TestFactory
    @Parity
    fun floorPctVectors() =
        ElbowVectors.run("floorPct") { i ->
            JsonPrimitive(floorPct(i.getValue("target").jsonPrimitive.int, i.getValue("max").jsonPrimitive.int))
        }

    @TestFactory
    @Parity
    fun elbowCapPctVectors() =
        ElbowVectors.run("elbowCapPct") { i ->
            JsonPrimitive(
                elbowCapPct(ElbowTestSupport.env(i.getValue("env")), ElbowTestSupport.pctQuery(i.getValue("query"))),
            )
        }

    @TestFactory
    @Parity
    fun elbowRestFactorVectors() =
        ElbowVectors.run("elbowRestFactor") { i ->
            val env = ElbowTestSupport.env(i.getValue("env"))
            JsonPrimitive(elbowRestFactor(env, ElbowTestSupport.volumeQuery(i.getValue("query"))))
        }

    // --- svojstva (elbow.test.ts)

    private val maxes: MaxTable =
        maxTable(
            mapOf(
                TestCode.Z to 20,
                TestCode.N to 16,
                TestCode.A to 30,
                TestCode.S to 50,
                TestCode.P to 30,
                TestCode.P_GUMA to 20,
                TestCode.B to 20,
                TestCode.BUR to 20,
            ),
        )

    private fun env(
        elbow: ElbowPhase,
        elbowWeek: Int = 0,
        dips: DipsPhase = DipsPhase.P0,
        dipsWeek: Int = 0,
        tolerated: List<ToleratedVolume>? = null,
    ) = ElbowModifierEnv(elbow, elbowWeek, dips, dipsWeek, maxes, tolerated)

    private fun ravne(
        sets: Int,
        item: ItemSpec,
        rest: RestSpec = RestSpec.Auto,
    ) = BlockSpec.Ravne(sets = sets, item = item, rest = rest)

    private fun expand(
        spec: BlockSpec,
        env: ElbowModifierEnv,
        factor: Double? = null,
    ): GeneratedBlock = expandBlock(spec, maxes, ExpandContext(modifiers = elbowBlockModifiers(env, factor)))

    @Test
    fun `serije x V - max(2, round) nikad vise od plana`() {
        val cases =
            listOf(
                Triple(5, 0.5, 3),
                Triple(4, 0.5, 2),
                Triple(3, 0.5, 2),
                Triple(2, 0.5, 2),
                Triple(1, 0.5, 1),
                Triple(10, 0.6, 6),
                Triple(7, 0.8, 6),
                Triple(6, 1.0, 6),
                Triple(12, 0.25, 3),
            )
        for ((s, v, out) in cases) assertEquals(out, scaleSets(s, v), "serije $s x V $v")
        assertEquals(16 * sqrt(0.5), scalePeak(16.0, 0.5), 1e-3)
        assertEquals(16.0, scalePeak(16.0, 1.0))
    }

    @Test
    fun `L0 ravne vuce - serije, plafon 60 posto, pauza x 1,5`() {
        val b = expand(ravne(5, ItemSpec(ExerciseCode.ZGIB, pct = 0.8), RestSpec.Fiksna(300)), env(ElbowPhase.L0))
        val actual = listOf(b.sets, b.items[0].pct, b.items[0].plannedPct, b.items[0].reps, b.restSec)
        assertEquals(listOf<Any?>(3, 0.6, 0.8, 12, 450), actual)
    }

    @Test
    fun `L0 piramida - vrh x sqrt(V), V je najmanji V u bloku`() {
        val spec =
            BlockSpec.PiramidaPuna(
                peak = FixedPeak(16),
                items = listOf(ItemSpec(ExerciseCode.NEUTRALNI_ZGIB), ItemSpec(ExerciseCode.SKLEK)),
                rest = RestSpec.Minimalna,
            )
        assertEquals(0.5, blockVolumeFactor(ElbowPhase.L0, spec))
        val b = expand(spec, env(ElbowPhase.L0), 0.5)
        assertEquals(ceil(16 * sqrt(0.5)).toInt(), b.meta.peak?.value)
    }

    @Test
    fun `EMOM - runde x V, interval x faktor pauze`() {
        fun emom(ex: ExerciseCode) =
            BlockSpec.Emom(intervalSec = 40, rounds = 15, items = listOf(ItemSpec(ex, pct = 0.2)))
        val l1 = expand(emom(ExerciseCode.ZGIB), env(ElbowPhase.L1))
        assertEquals(listOf<Any?>(9, 60), listOf(l1.sets, l1.emomIntervalSec))
        val l2 = expand(emom(ExerciseCode.SKLEK), env(ElbowPhase.L2))
        assertEquals(listOf<Any?>(14, 50), listOf(l2.sets, l2.emomIntervalSec))
    }

    @Test
    fun `V po obrascu - noge 100 posto, P tok i core bez V, upit bez zamena`() {
        val e = ElbowPhase.L0
        assertEquals(1.0, blockVolumeFactor(e, ravne(6, ItemSpec(ExerciseCode.BUGARSKI_CUCANJ, pct = 0.3))))
        val dipsFlow = ravne(6, ItemSpec(ExerciseCode.USKI_SKLEK, pct = 0.3, substitutedFrom = ExerciseCode.PROPADANJE))
        assertEquals(1.0, blockVolumeFactor(e, dipsFlow))
        val pullPush =
            VolumeQuery(
                BlockKind.SUPERSET,
                listOf(Pattern.VUCA, Pattern.POTISAK),
                listOf(ExerciseCode.ZGIB, ExerciseCode.SKLEK),
            )
        assertEquals(0.5, queryVolumeFactor(e, pullPush))
        assertEquals(
            1.0,
            queryVolumeFactor(e, VolumeQuery(BlockKind.ABS, listOf(Pattern.CORE), listOf(ExerciseCode.CRUNCH))),
        )
        // Blokovi bez serija iz sablona (tekst) ne menjaju V.
        assertEquals(1.0, blockVolumeFactor(e, BlockSpec.Tekst(text = "x")))
        assertTrue(volumeAdjustable(ravne(1, ItemSpec(ExerciseCode.ZGIB))))
    }

    @Test
    fun `plafoni - vuca, sklek, P3 guma, P4 propadanje (60, 70, 80 posto, pa L pravila)`() {
        assertEquals(0.7, capFor(env(ElbowPhase.L2, elbowWeek = 1), ExerciseCode.ZGIB))
        assertEquals(0.75, capFor(env(ElbowPhase.L1), ExerciseCode.INCLINE_SKLEK))
        assertNull(capFor(env(ElbowPhase.L1), ExerciseCode.BUGARSKI_CUCANJ))
        assertEquals(0.5, capFor(env(ElbowPhase.L3, dips = DipsPhase.P3), ExerciseCode.PROPADANJE_GUMA))
        assertNull(capFor(env(ElbowPhase.L3, dips = DipsPhase.P2), ExerciseCode.NEGATIV_PROPADANJE))

        fun week(w: Int) = capFor(env(ElbowPhase.L4, dips = DipsPhase.P4, dipsWeek = w), ExerciseCode.PROPADANJE)
        assertEquals(listOf(0.6, 0.7, 0.8, 1.0), (0..3).map(::week))
        assertEquals(0.8, capFor(env(ElbowPhase.L2, dips = DipsPhase.P4, dipsWeek = 2), ExerciseCode.PROPADANJE))
    }

    @Test
    fun `pauza - P blok ima faktor P faze, noge 1`() {
        val rf = checkNotNull(elbowBlockModifiers(env(ElbowPhase.L0, dips = DipsPhase.P3), null).restFactor)
        assertEquals(
            1.25,
            rf(VolumeQuery(BlockKind.RAVNE, listOf(Pattern.POTISAK), listOf(ExerciseCode.PROPADANJE_GUMA))),
        )
        assertEquals(1.0, rf(VolumeQuery(BlockKind.RAVNE, listOf(Pattern.NOGE), listOf(ExerciseCode.CUCANJ))))
        assertEquals(1.5, rf(VolumeQuery(BlockKind.RAVNE, listOf(Pattern.VUCA), listOf(ExerciseCode.ZGIB))))
    }

    @Test
    fun `floorPct je najmanji procenat sa 2 decimale koji daje cilj`() {
        for ((target, max) in listOf(5 to 45, 1 to 20, 8 to 10, 27 to 45, 10 to 100)) {
            val p = floorPct(target, max)
            assertEquals(target, ceil(round(p * max * 1e9) / 1e9).toInt(), "floorPct($target, $max)")
            assertTrue(abs(p * 100 - round(p * 100)) < 1e-9)
        }
    }

    @Test
    fun `po seriji - granica pobedjuje plafon, ali ne prelazi plan`() {
        val e = env(ElbowPhase.L0, tolerated = listOf(ToleratedVolume(ExerciseCode.ZGIB, repsPerSet = 16)))
        val q = PctQuery(BlockKind.RAVNE, ExerciseCode.ZGIB, Pattern.VUCA, TestCode.Z, 0.9)
        val p = elbowCapPct(e, q)
        assertTrue(p > 0.6)
        assertEquals(16, ceil(round(p * 20 * 1e9) / 1e9).toInt())
        // plan je ispod granice: ostaje plan
        assertEquals(0.5, elbowCapPct(e, q.copy(pct = 0.5)))
        // seme (piramide) se ne diraju po seriji
        assertEquals(0.6, elbowCapPct(e, q.copy(blockKind = BlockKind.PIRAMIDA_PUNA)))
        // bez maxa baze nema donje granice
        assertEquals(0.6, elbowCapPct(e.copy(maxes = null), q))
        assertEquals(0.6, elbowCapPct(e, q.copy(base = null)))
        val b = expand(ravne(5, ItemSpec(ExerciseCode.ZGIB, pct = 0.9)), e)
        assertEquals(16, b.items[0].reps)
    }

    private fun total(
        blocks: List<GeneratedBlock>,
        e: ExerciseCode,
    ): Int = dayVolumes(blocks)[e] ?: 0

    private fun expander(
        specs: List<BlockSpec>,
        e: ElbowModifierEnv,
    ): (List<Double>) -> List<GeneratedBlock> =
        { f ->
            specs.mapIndexed { i, s ->
                expandBlock(s, maxes, ExpandContext(position = i, modifiers = elbowBlockModifiers(e, f[i])))
            }
        }

    @Test
    fun `ukupno po treningu - V se podize do granice, najvise do punog plana`() {
        val specs = listOf<BlockSpec>(ravne(10, ItemSpec(ExerciseCode.SKLEK, pct = 0.4)))
        val e = env(ElbowPhase.L0)
        val expand = expander(specs, e)
        val nominal = specs.map { blockVolumeFactor(e.elbow, it) }
        assertEquals(listOf(0.7), nominal)
        assertEquals(7 * 20, total(expand(nominal), ExerciseCode.SKLEK))
        val up = controlVolume(VolumeControl(nominal, expand, emptyMap(), mapOf(ExerciseCode.SKLEK to 170.0)))
        assertTrue(total(up.blocks, ExerciseCode.SKLEK) >= 170)
        assertEquals(VolumeLimit.TOLERISANO, up.limitedBy[0])
        val capped = controlVolume(VolumeControl(nominal, expand, emptyMap(), mapOf(ExerciseCode.SKLEK to 5000.0)))
        assertEquals(200, total(capped.blocks, ExerciseCode.SKLEK))
        assertEquals(1.0, capped.factors[0])
    }

    @Test
    fun `rast do 15 posto - V se spusta dok vezba ne stane u granicu, tolerisano pobedjuje`() {
        val specs = listOf<BlockSpec>(ravne(10, ItemSpec(ExerciseCode.ZGIB, pct = 0.3)))
        val expand = expander(specs, env(ElbowPhase.L4))
        val limit = mapOf(ExerciseCode.ZGIB to 40 * 1.15)
        val r = controlVolume(VolumeControl(listOf(1.0), expand, limit, emptyMap()))
        assertTrue(total(r.blocks, ExerciseCode.ZGIB) <= 46)
        assertEquals(VolumeLimit.RAST, r.limitedBy[0])
        val both =
            controlVolume(
                VolumeControl(
                    listOf(1.0),
                    expand,
                    mapOf(ExerciseCode.ZGIB to 46.0),
                    mapOf(ExerciseCode.ZGIB to 60.0),
                ),
            )
        assertTrue(total(both.blocks, ExerciseCode.ZGIB) >= 60)
        // Blok na koji V ne deluje (`adjustable = false`) ostaje na punom planu.
        val fixed = controlVolume(VolumeControl(listOf(1.0), expand, limit, emptyMap(), adjustable = listOf(false)))
        assertEquals(total(expand(listOf(1.0)), ExerciseCode.ZGIB), total(fixed.blocks, ExerciseCode.ZGIB))
    }

    @Test
    fun `volumen stavke - sema, JR x serije, vreme 0`() {
        val jr =
            expandBlock(
                BlockSpec.Jr(
                    sets = 3,
                    peak = FixedPeak(4),
                    item = ItemSpec(ExerciseCode.SKLEK),
                    rest = RestSpec.ActiveRest(),
                ),
                maxes,
            )
        assertEquals(30, itemVolume(jr, jr.items[0]))
        val hold = expandBlock(ravne(3, ItemSpec(ExerciseCode.ZADRZAJ_GORE_PROPADANJE, durationSec = 20)), maxes)
        assertEquals(0, itemVolume(hold, hold.items[0]))
        assertTrue(!isGrowthTracked(hold.items[0]))
    }
}
