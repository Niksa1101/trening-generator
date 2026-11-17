package dev.trening.engine.blocks

import dev.trening.engine.bases.maxTable
import dev.trening.engine.blocks.kinds.expandStraightSets
import dev.trening.engine.formula.jsRoundInt
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DraftItem
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExpandContext
import dev.trening.engine.model.FixedPeak
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.IDENTITY_MODIFIERS
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.PartialModifiers
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PctPeak
import dev.trening.engine.model.PeakSource
import dev.trening.engine.model.PyramidKind
import dev.trening.engine.model.RestExtra
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.SeriesShape
import dev.trening.engine.model.SumPctPeak
import dev.trening.engine.model.TalasRest
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TempoCode
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.ToFailure
import dev.trening.engine.model.VolumePeak
import dev.trening.engine.model.decode
import dev.trening.engine.model.descending
import dev.trening.engine.model.metaOf
import dev.trening.engine.model.peak
import dev.trening.engine.model.setFormulas
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.sqrt

/**
 * Port `web/tests/engine/blocks.test.ts` za jednostavne vrste (ravne, tempo, top + back-off, silazne, piramide,
 * lestvice, JR/ladder, talas, myo, tekst, test), validaciju stavki i maxeva, modifikatore (koraci 6-10) i `expandBlocks`.
 * Slozene vrste (superset, kompleks, EMOM, kruzni, ABS/HIIT, active rest, th_bh, penalty) su T037.
 */
class BlocksTest {
    private val letnji =
        maxTable(
            mapOf(
                TestCode.AZ to 11,
                TestCode.Z to 45,
                TestCode.Zs to 51,
                TestCode.N to 35,
                TestCode.A to 50,
                TestCode.P to 60,
                TestCode.Ps to 70,
                TestCode.S to 86,
                TestCode.B to 20,
            ),
            mapOf(TestCode.Z to "crvena"),
        )
    private val beast =
        maxTable(
            mapOf(
                TestCode.AZ to 7,
                TestCode.Z to 43,
                TestCode.Zs to 46,
                TestCode.A to 60,
                TestCode.P to 60,
                TestCode.Ps to 75,
                TestCode.S to 83,
                TestCode.B to 30,
            ),
        )
    private val zimski =
        maxTable(
            mapOf(
                TestCode.AZ to 3,
                TestCode.Z to 16,
                TestCode.Zs to 21,
                TestCode.N to 15,
                TestCode.A to 38,
                TestCode.P to 40,
                TestCode.Ps to 47,
                TestCode.S to 58,
                TestCode.B to 30,
            ),
        )

    private val auto: RestSpec = RestSpec.Auto

    private fun item(
        exercise: ExerciseCode,
        pct: Double? = null,
        base: TestCode? = null,
    ) = ItemSpec(exercise = exercise, pct = pct, base = base)

    private fun expand(
        spec: BlockSpec,
        maxes: MaxTable,
        ctx: ExpandContext = ExpandContext(),
    ): GeneratedBlock = expandBlock(spec, maxes, ctx)

    private fun fails(
        code: String,
        spec: BlockSpec,
        maxes: MaxTable,
        ctx: ExpandContext = ExpandContext(),
    ): EngineException {
        val e = assertThrows(EngineException::class.java) { expand(spec, maxes, ctx) }
        assertEquals(code, e.code)
        return e
    }

    /** DB check: tacno jedno od `reps`, `repsScheme`, `durationSec`. */
    private fun assertOneDose(items: List<GeneratedItem>) {
        for (i in items) {
            assertEquals(1, listOfNotNull(i.reps, i.repsScheme, i.durationSec).size, i.exerciseCode.code)
        }
    }

    // ---------------------------------------------------------------------------------------------
    // ravne, tempo
    // ---------------------------------------------------------------------------------------------

    @Test
    fun `ravne - formula, guma, pozicija, pauza 300s`() {
        val b =
            expand(
                BlockSpec.Ravne(5, item(ExerciseCode.ZGIB, 0.6), auto),
                letnji,
                ExpandContext(position = 3),
            )
        assertEquals(3, b.position)
        assertEquals(BlockKind.RAVNE, b.kind)
        assertNull(b.label)
        assertEquals(5, b.sets)
        assertEquals(RestKind.FIKSNA, b.restKind)
        assertEquals(300, b.restSec)
        assertEquals(
            GeneratedItem(
                position = 0,
                exerciseCode = ExerciseCode.ZGIB,
                baseCode = TestCode.Z,
                baseValue = 45,
                pct = 0.6,
                plannedPct = 0.6,
                reps = 27,
                perLeg = false,
                band = "crvena",
            ),
            b.items[0],
        )
    }

    @Test
    fun `noge - po nozi iz kataloga, wall sit vreme, opseg pauze u meta`() {
        val items =
            listOf(
                item(ExerciseCode.BUGARSKI_CUCANJ, 0.4),
                ItemSpec(exercise = ExerciseCode.WALL_SIT, durationSec = 60),
                ItemSpec(exercise = ExerciseCode.SKOK_ISKORAK, pct = 0.35, perLeg = false),
            )
        // Superset je T037, ali deli `expandStraightSets` sa ravne/tempo; ovde se proverava taj zajednicki deo.
        val env = ExpandEnv(beast, IDENTITY_MODIFIERS, BlockKind.SUPERSET, null, 0, null, null)
        val straight = env.expandStraightSets(items, 5, RestSpec.Fiksna(60, 90)) { "Superset ×$it" }
        assertEquals("Superset ×5", straight.label)
        assertEquals(
            listOf(
                listOf(ExerciseCode.BUGARSKI_CUCANJ, 12, null, true),
                listOf(ExerciseCode.WALL_SIT, null, 60, false),
                listOf(ExerciseCode.SKOK_ISKORAK, 11, null, false),
            ),
            straight.items.map { listOf(it.exerciseCode, it.reps, it.durationSec, it.perLeg) },
        )
        assertNull(straight.items[1].baseCode)
        assertEquals(90, straight.meta[MetaKeys.REST_MAX_SEC]?.jsonPrimitive?.int)
        assertOneDose(straight.items)
    }

    @Test
    fun `tempo 30X0 - Zimski D8, Z 4x35 posto = 6`() {
        val b =
            expand(
                BlockSpec.Tempo(TempoCode.T30X0, 4, item(ExerciseCode.ZGIB, 0.35), RestSpec.Fiksna(120)),
                zimski,
            )
        assertEquals("Tempo 30X0", b.label)
        assertEquals("30X0", b.meta[MetaKeys.TEMPO]?.jsonPrimitive?.content)
        assertEquals(4, b.sets)
        assertEquals(6, b.items[0].reps)
    }

    @Test
    fun `label i meta iz sablona imaju prednost i prenose se`() {
        val b =
            expand(
                BlockSpec.Ravne(
                    2,
                    ItemSpec(exercise = ExerciseCode.SKLEK, fixedReps = 10, note = "lagano"),
                    RestSpec.Nema,
                    label = "Otvarač",
                    meta = metaOf("izvor" to JsonPrimitive("9.3")),
                ),
                letnji,
            )
        assertEquals("Otvarač", b.label)
        assertEquals("9.3", b.meta["izvor"]?.jsonPrimitive?.content)
        assertEquals(10, b.items[0].reps)
        assertEquals("lagano", b.items[0].note)
        assertEquals(RestKind.NEMA, b.restKind)
    }

    @Test
    fun `ulazna meta se ne menja izmenama prosirenja`() {
        val input = metaOf("izvor" to JsonPrimitive("9.3"))
        val spec =
            BlockSpec.Tempo(TempoCode.T20X0, 3, item(ExerciseCode.ZGIB, 0.35), RestSpec.Fiksna(120), meta = input)
        val b = expand(spec, zimski)
        assertEquals(setOf("izvor", MetaKeys.TEMPO), b.meta.keys)
        assertEquals(setOf("izvor"), input.keys)
    }

    // ---------------------------------------------------------------------------------------------
    // top + back-off
    // ---------------------------------------------------------------------------------------------

    @Test
    fun `top back-off - Letnji D36, Z 90 posto Zs, 80-70-65 posto Z daje 46-36-32-30 sa formulama po seriji`() {
        val b =
            expand(
                BlockSpec.TopBackoff(item(ExerciseCode.ZGIB, 0.9, TestCode.Zs), listOf(0.8, 0.7, 0.65), rest = auto),
                letnji,
            )
        assertEquals(4, b.sets)
        assertEquals(360, b.restSec)
        val it = b.items[0]
        assertEquals(TestCode.Zs, it.baseCode)
        assertEquals(51, it.baseValue)
        assertEquals(0.9, it.pct)
        assertNull(it.reps)
        assertEquals(listOf(46, 36, 32, 30), it.repsScheme)
        assertEquals(
            listOf("0.9×Zs", "0.8×Z", "0.7×Z", "0.65×Z"),
            b.meta.setFormulas
                ?.get("0")
                ?.map { "${it.pct}×${it.base.code}" },
        )
    }

    @Test
    fun `top back-off - Letnji D43, propadanje 105 posto Ps`() {
        val b =
            expand(
                BlockSpec.TopBackoff(
                    item(ExerciseCode.PROPADANJE, 1.05, TestCode.Ps),
                    listOf(0.7, 0.6, 0.55),
                    rest = RestSpec.Fiksna(300),
                ),
                letnji,
            )
        assertEquals(listOf(74, 42, 36, 33), b.items[0].repsScheme)
    }

    @Test
    fun `top back-off - MAX top serija koristi pct 1 za pauzu i bazu back-off serija`() {
        val b =
            expand(
                BlockSpec.TopBackoff(
                    ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB, max = true),
                    listOf(0.8),
                    backoffBase = TestCode.AZ,
                    rest = auto,
                ),
                letnji,
            )
        assertEquals(listOf(11, 9), b.items[0].repsScheme)
        assertEquals(150, b.restSec)
    }

    // ---------------------------------------------------------------------------------------------
    // silazne
    // ---------------------------------------------------------------------------------------------

    @Test
    fun `silazne - S 58 daje 30-27-24-21-18, pct = dno, meta descending`() {
        val b = expand(BlockSpec.Silazne(0.5, 0.3, item = ItemSpec(exercise = ExerciseCode.SKLEK), rest = auto), zimski)
        assertEquals(listOf(30, 27, 24, 21, 18), b.items[0].repsScheme)
        assertEquals(0.3, b.items[0].pct)
        assertEquals(0.3, b.items[0].plannedPct)
        assertEquals(5, b.sets)
        assertEquals(RestKind.MINIMALNA, b.restKind)
        val d = b.meta.descending
        assertEquals(0.5, d?.pTop)
        assertEquals(0.3, d?.pBottom)
        assertEquals(0.05, d?.stepPct)
        assertEquals(3, d?.stepReps)
        assertNull(d?.capReps)
    }

    @Test
    fun `silazne - Zimski D13, Z 16, 5 serija od 25 posto daje 8 do 4`() {
        val b =
            expand(
                BlockSpec.Silazne(
                    0.5,
                    0.25,
                    sets = 5,
                    item = ItemSpec(exercise = ExerciseCode.ZGIB),
                    rest = RestSpec.Minimalna,
                ),
                zimski,
            )
        assertEquals(listOf(8, 7, 6, 5, 4), b.items[0].repsScheme)
    }

    @Test
    fun `silazne - plafon seku gornje serije i upisuje capReps`() {
        val capped = PartialModifiers(capPct = { minOf(it.pct, 0.4) })
        val b =
            expand(
                BlockSpec.Silazne(0.5, 0.3, item = ItemSpec(exercise = ExerciseCode.SKLEK), rest = auto),
                zimski,
                ExpandContext(modifiers = capped),
            )
        assertEquals(24, b.meta.descending?.capReps)
        assertEquals(listOf(24, 24, 24, 21, 18), b.items[0].repsScheme)
    }

    @Test
    fun `silazne - greske bez baze i neispravan broj serija`() {
        val wall =
            BlockSpec.Silazne(
                0.5,
                0.3,
                item = ItemSpec(exercise = ExerciseCode.WALL_SIT),
                rest = RestSpec.Minimalna,
            )
        fails("invalid_item", wall, zimski)
        val zero =
            BlockSpec.Silazne(
                0.5,
                0.3,
                sets = 0,
                item = ItemSpec(exercise = ExerciseCode.SKLEK),
                rest = RestSpec.Minimalna,
            )
        fails("invalid_spec", zero, zimski)
    }

    // ---------------------------------------------------------------------------------------------
    // piramide i lestvice
    // ---------------------------------------------------------------------------------------------

    @Test
    fun `piramida silazna - Letnji D11, vrh 40 posto N = 14, ista sema za obe vezbe`() {
        val b =
            expand(
                BlockSpec.PiramidaSilazna(
                    PctPeak(0.4),
                    listOf(
                        ItemSpec(exercise = ExerciseCode.SIROKI_NEUTRALNI_ZGIB),
                        ItemSpec(exercise = ExerciseCode.PIKE_SKLEK),
                    ),
                    auto,
                ),
                letnji,
            )
        assertEquals("Silazna piramida", b.label)
        assertEquals(RestKind.DO, b.restKind)
        assertEquals(60, b.restSec)
        assertEquals(14, b.sets)
        assertEquals(14, b.items[0].repsScheme?.first())
        assertEquals(b.items[0].repsScheme, b.items[1].repsScheme)
        assertEquals(TestCode.N, b.items[1].baseCode)
        assertEquals(35, b.items[1].baseValue)
        assertEquals(0.4, b.items[1].pct)
        assertEquals(14, b.meta.peak?.value)
        assertEquals(PeakSource.PCT, b.meta.peak?.source)
        assertNull(b.meta.peak?.target)
    }

    @Test
    fun `piramida silazna - Letnji D18, vrhovi plus 1 i fiksni vrh 14`() {
        val plus =
            expand(
                BlockSpec.PiramidaSilazna(
                    PctPeak(0.35, plus = 1),
                    listOf(ItemSpec(exercise = ExerciseCode.NEUTRALNI_ZGIB)),
                    auto,
                ),
                letnji,
            )
        assertEquals(14, plus.items[0].repsScheme?.first())
        assertEquals(1, plus.meta.peak?.plus)
        val fixed =
            expand(
                BlockSpec.PiramidaSilazna(
                    FixedPeak(14),
                    listOf(
                        ItemSpec(exercise = ExerciseCode.AUSTRALIJSKI_ZGIB),
                        ItemSpec(exercise = ExerciseCode.INCLINE_SKLEK),
                    ),
                    RestSpec.Do(60),
                ),
                letnji,
            )
        assertNull(fixed.items[0].baseCode)
        assertNull(fixed.items[0].pct)
        assertEquals(14, fixed.items[0].repsScheme?.size)
        assertEquals(PeakSource.FIXED, fixed.meta.peak?.source)
    }

    @Test
    fun `piramida puna - Letnji D25 i D39, vrh 30 posto A = 15 i vrh 15 dva puta`() {
        val b =
            expand(
                BlockSpec.PiramidaPuna(
                    PctPeak(0.3),
                    listOf(
                        ItemSpec(exercise = ExerciseCode.AUSTRALIJSKI_CHIN_UP),
                        ItemSpec(exercise = ExerciseCode.SKULLCRUSHER),
                        ItemSpec(exercise = ExerciseCode.BENCH_DIPS),
                    ),
                    auto,
                ),
                letnji,
            )
        assertEquals("Puna piramida", b.label)
        assertEquals(RestKind.MINIMALNA, b.restKind)
        assertEquals((1..15).toList() + (14 downTo 1).toList(), b.items[0].repsScheme)
        val twice =
            expand(
                BlockSpec.PiramidaPuna(
                    PctPeak(0.4, plus = 1, repeatPeak = true),
                    listOf(ItemSpec(exercise = ExerciseCode.CHIN_UP), ItemSpec(exercise = ExerciseCode.SKLEK)),
                    RestSpec.Minimalna,
                ),
                letnji,
            )
        val s = twice.items[0].repsScheme.orEmpty()
        assertEquals(2, s.count { it == 15 })
        assertEquals(240, s.sum())
        assertEquals(true, twice.meta.peak?.repeatPeak)
    }

    @Test
    fun `lestvica - Beast D8, Z 3,5 x Z daje 17, P korak 2 daje 28`() {
        val z =
            expand(
                BlockSpec.Lestvica(
                    VolumePeak(3.5),
                    items = listOf(ItemSpec(exercise = ExerciseCode.ZGIB)),
                    rest = auto,
                ),
                beast,
            )
        assertEquals(17, z.items[0].repsScheme?.last())
        assertEquals(17, z.sets)
        assertEquals(90, z.restSec)
        assertEquals(150.5, z.meta.peak?.target)
        assertEquals(PeakSource.VOLUME_X, z.meta.peak?.source)
        val p =
            expand(
                BlockSpec.Lestvica(
                    VolumePeak(3.5),
                    step = 2,
                    items = listOf(ItemSpec(exercise = ExerciseCode.PROPADANJE)),
                    rest = auto,
                ),
                beast,
            )
        assertEquals(28, p.items[0].repsScheme?.last())
        assertEquals(210, p.items[0].repsScheme?.sum())
        assertEquals(2, p.meta.peak?.step)
    }

    @Test
    fun `lestvica - Beast D43, sklek 2-4 do 40 posto S = 34, sir N = pola 17, nedelja 8 plus 1 daje 36 i 18`() {
        fun spec(plus: Int) =
            BlockSpec.Lestvica(
                PctPeak(0.4, TestCode.S, plus = plus),
                step = 2,
                items =
                    listOf(
                        ItemSpec(exercise = ExerciseCode.SKLEK),
                        ItemSpec(exercise = ExerciseCode.SIROKI_NEUTRALNI_ZGIB, schemeFactor = 0.5),
                    ),
                rest = RestSpec.Do(90),
            )
        assertEquals(listOf(34, 17), expand(spec(0), beast).items.map { it.repsScheme?.last() })
        assertEquals(listOf(36, 18), expand(spec(1), beast).items.map { it.repsScheme?.last() })
    }

    @Test
    fun `lestvica - Beast D46, Z 1 do 35 posto Z = 16, isti broj burpija`() {
        val b =
            expand(
                BlockSpec.Lestvica(
                    PctPeak(0.35),
                    items = listOf(ItemSpec(exercise = ExerciseCode.ZGIB), ItemSpec(exercise = ExerciseCode.BURPI)),
                    rest = RestSpec.Minimalna,
                ),
                beast,
            )
        assertEquals(listOf(16, 16), b.items.map { it.repsScheme?.last() })
    }

    @Test
    fun `lestvica - suma procenata daje najveci vrh ciji zbir staje u cilj`() {
        val b =
            expand(
                BlockSpec.Lestvica(
                    SumPctPeak(0.55),
                    items = listOf(ItemSpec(exercise = ExerciseCode.PROPADANJE)),
                    rest = RestSpec.Do(90),
                ),
                zimski,
            )
        assertEquals(6, b.meta.peak?.value)
        assertEquals(22.0, b.meta.peak?.target)
        assertEquals(PeakSource.SUM_PCT, b.meta.peak?.source)
        assertEquals(0.55, b.items[0].plannedPct)
    }

    @Test
    fun `lestvica do otkaza - AZ 1 do AZ, pauza Do 150s`() {
        val b =
            expand(
                BlockSpec.Lestvica(
                    ToFailure(true),
                    items = listOf(ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB)),
                    rest = auto,
                ),
                beast,
            )
        assertEquals("Lestvica do otkaza", b.label)
        assertEquals(RestKind.DO, b.restKind)
        assertEquals(150, b.restSec)
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7), b.items[0].repsScheme)
        assertEquals("do otkaza", b.items[0].note)
        assertEquals(TestCode.AZ, b.items[0].baseCode)
        assertEquals(PeakSource.TO_FAILURE, b.meta.peak?.source)
        fails(
            "invalid_spec",
            BlockSpec.Lestvica(
                ToFailure(true),
                items = listOf(ItemSpec(exercise = ExerciseCode.WALL_SIT)),
                rest = auto,
            ),
            beast,
        )
    }

    @Test
    fun `piramide - greske bez stavki, vrh bez baze i bez maxa`() {
        fails("invalid_spec", BlockSpec.PiramidaPuna(PctPeak(0.4), emptyList(), auto), letnji)
        fails("invalid_spec", BlockSpec.Lestvica(ToFailure(true), items = emptyList(), rest = auto), letnji)
        fails(
            "invalid_spec",
            BlockSpec.PiramidaPuna(PctPeak(0.4), listOf(ItemSpec(exercise = ExerciseCode.WALL_SIT)), auto),
            letnji,
        )
        val e =
            fails(
                "missing_max",
                BlockSpec.PiramidaSilazna(
                    PctPeak(0.4),
                    listOf(ItemSpec(exercise = ExerciseCode.SIROKI_NEUTRALNI_ZGIB)),
                    auto,
                ),
                beast,
            )
        assertEquals("Nema maxa za bazu N", e.message)
    }

    // ---------------------------------------------------------------------------------------------
    // JR / ladder
    // ---------------------------------------------------------------------------------------------

    @Test
    fun `JR i ladder - Zimski D24, JR propadanje 3x(1-6), ladder 3x(1-7), JR sklek 3x(1-8)`() {
        val jr =
            expand(
                BlockSpec.Jr(3, SumPctPeak(0.55), ItemSpec(exercise = ExerciseCode.PROPADANJE), auto),
                zimski,
            )
        assertEquals("JR 3×(1–6)", jr.label)
        assertEquals(3, jr.sets)
        assertEquals(RestKind.ACTIVE_REST, jr.restKind)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), jr.items[0].repsScheme)
        assertEquals("4s gore, 4s dole", jr.meta[MetaKeys.HOLD]?.jsonPrimitive?.content)
        assertEquals(6, jr.meta.peak?.value)
        assertEquals(PeakSource.SUM_PCT, jr.meta.peak?.source)
        assertEquals(22.0, jr.meta.peak?.target)
        val ladder =
            expand(
                BlockSpec.Ladder(3, SumPctPeak(0.7), ItemSpec(exercise = ExerciseCode.PROPADANJE), auto),
                zimski,
            )
        assertEquals("Ladder 3×(1–7)", ladder.label)
        assertEquals(7, ladder.items[0].repsScheme?.last())
        assertEquals("4s gore", ladder.meta[MetaKeys.HOLD]?.jsonPrimitive?.content)
        val sklek =
            expand(
                BlockSpec.Jr(3, SumPctPeak(0.65), ItemSpec(exercise = ExerciseCode.SKLEK), RestSpec.ActiveRest()),
                zimski,
            )
        assertEquals(8, sklek.items[0].repsScheme?.last())
    }

    @Test
    fun `JR i ladder - MAXXING piramida 1-N-N-1 (D69-engine)`() {
        val b =
            expand(
                BlockSpec.Jr(
                    2,
                    SumPctPeak(0.75, repeatPeak = true),
                    ItemSpec(exercise = ExerciseCode.PROPADANJE),
                    auto,
                    shape = SeriesShape.PIRAMIDA,
                ),
                zimski,
            )
        // 75% P 40 = 30 -> najveci n sa n(n+1) <= 30 je 5
        assertEquals(5, b.meta.peak?.value)
        assertEquals(listOf(1, 2, 3, 4, 5, 5, 4, 3, 2, 1), b.items[0].repsScheme)
        assertEquals("Piramida 2×(1–5–5–1)", b.label)
        assertEquals(PyramidKind.PUNA, b.meta.peak?.shape)
        val single =
            expand(
                BlockSpec.Ladder(
                    2,
                    PctPeak(0.2),
                    ItemSpec(exercise = ExerciseCode.PROPADANJE),
                    auto,
                    shape = SeriesShape.PIRAMIDA,
                ),
                zimski,
            )
        assertEquals("Piramida 2×(1–8–1)", single.label)
    }

    @Test
    fun `JR - broj serija mora biti pozitivan`() {
        fails("invalid_spec", BlockSpec.Jr(0, PctPeak(0.2), ItemSpec(exercise = ExerciseCode.PROPADANJE), auto), zimski)
    }

    // ---------------------------------------------------------------------------------------------
    // talas
    // ---------------------------------------------------------------------------------------------

    private fun talasItems(vararg items: ItemSpec) = items.toList()

    @Test
    fun `talas - Beast D22, grupe 5-4-3-2-1, pauza 5s po ponavljanju propadanja`() {
        val b =
            expand(
                BlockSpec.Talas(
                    listOf(5, 4, 3, 2, 1),
                    listOf(0.2, 0.3, 0.4, 0.5, 0.6),
                    talasItems(
                        ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB, fixedReps = 1),
                        ItemSpec(exercise = ExerciseCode.PROPADANJE_NA_SIPCI),
                    ),
                    TalasRest(5),
                ),
                beast,
            )
        assertEquals(15, b.sets)
        assertEquals(RestKind.PO_PONAVLJANJU, b.restKind)
        assertEquals(5, b.restPerRepSec)
        assertEquals(1, b.items[0].reps)
        assertNull(b.items[0].baseCode)
        assertEquals(
            listOf(12, 12, 12, 12, 12, 18, 18, 18, 18, 24, 24, 24, 30, 30, 36),
            b.items[1].repsScheme,
        )
        assertEquals(TestCode.P, b.items[1].baseCode)
        assertEquals(0.2, b.items[1].pct)
        assertEquals(listOf(5, 4, 3, 2, 1), b.meta.decode<List<Int>>(MetaKeys.GROUPS))
        assertEquals(listOf(60, 90, 120, 150, 180), b.meta.decode<List<Int>>(MetaKeys.GROUP_REST_SEC))
        assertEquals(
            15,
            b.meta.setFormulas
                ?.get("1")
                ?.size,
        )
        assertOneDose(b.items)
    }

    @Test
    fun `talas - Beast D43, sa zgibom i dodatkom na pauzu po grupi`() {
        val b =
            expand(
                BlockSpec.Talas(
                    listOf(5, 4, 3, 2, 1),
                    listOf(0.2, 0.3, 0.4, 0.5, 0.6),
                    talasItems(
                        ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB, fixedReps = 1),
                        ItemSpec(exercise = ExerciseCode.PROPADANJE_NA_SIPCI),
                        ItemSpec(exercise = ExerciseCode.ZGIB),
                    ),
                    TalasRest(5, RestExtra.PerGroup(listOf(30, 30, 60, 60, 60))),
                ),
                beast,
            )
        assertEquals(listOf(90, 120, 180, 210, 240), b.meta.decode<List<Int>>(MetaKeys.GROUP_REST_SEC))
        assertEquals(listOf(30, 30, 60, 60, 60), b.meta.decode<List<Int>>(MetaKeys.REST_EXTRA_SEC))
        assertEquals(listOf(9, 13, 18, 22, 26), b.items[2].repsScheme?.distinct())
    }

    @Test
    fun `talas - konstantan dodatak i bez procentnih stavki`() {
        val b =
            expand(
                BlockSpec.Talas(
                    listOf(1, 1),
                    listOf(0.2, 0.3),
                    talasItems(ItemSpec(exercise = ExerciseCode.PROPADANJE_NA_SIPCI)),
                    TalasRest(5, RestExtra.One(30)),
                ),
                beast,
            )
        assertEquals(listOf(90, 120), b.meta.decode<List<Int>>(MetaKeys.GROUP_REST_SEC))
        assertEquals(30, b.meta[MetaKeys.REST_EXTRA_SEC]?.jsonPrimitive?.int)
        val onlyFixed =
            expand(
                BlockSpec.Talas(
                    listOf(2),
                    listOf(0.2),
                    talasItems(ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB, fixedReps = 1)),
                    TalasRest(5),
                ),
                beast,
            )
        assertEquals(listOf(0), onlyFixed.meta.decode<List<Int>>(MetaKeys.GROUP_REST_SEC))
        assertNull(onlyFixed.meta[MetaKeys.REST_EXTRA_SEC])
    }

    @Test
    fun `talas - greske grupe i procenti razlicite duzine, prazno i nula`() {
        val zgib = talasItems(ItemSpec(exercise = ExerciseCode.ZGIB))
        fails("invalid_spec", BlockSpec.Talas(listOf(1), listOf(0.2, 0.3), zgib, TalasRest(5)), beast)
        fails("invalid_spec", BlockSpec.Talas(emptyList(), emptyList(), zgib, TalasRest(5)), beast)
        fails("invalid_spec", BlockSpec.Talas(listOf(0), listOf(0.2), zgib, TalasRest(5)), beast)
    }

    // ---------------------------------------------------------------------------------------------
    // myo
    // ---------------------------------------------------------------------------------------------

    @Test
    fun `myo - Zimski D25, 80-70-60-50 posto Zs plus 3 plus 2 daje 17-15-13-11`() {
        val b =
            expand(
                BlockSpec.Myo(listOf(0.8, 0.7, 0.6, 0.5), listOf(3, 2), item(ExerciseCode.ZGIB, base = TestCode.Zs)),
                zimski,
            )
        assertEquals("Myo setovi", b.label)
        assertEquals(4, b.sets)
        assertEquals(180, b.restSec)
        assertEquals(listOf(17, 15, 13, 11), b.items[0].repsScheme)
        assertEquals(TestCode.Zs, b.items[0].baseCode)
        assertEquals(0.8, b.items[0].pct)
        assertEquals("+3+2 (10–15s između delova)", b.items[0].note)
        assertEquals(listOf(3, 2), b.meta.decode<List<Int>>(MetaKeys.MYO_TAIL))
        assertEquals(
            listOf(0.8, 0.7, 0.6, 0.5),
            b.meta.setFormulas
                ?.get("0")
                ?.map { it.pct },
        )
    }

    @Test
    fun `myo - bez repa, sa zadatom pauzom, greska bez procenata`() {
        val b =
            expand(
                BlockSpec.Myo(
                    listOf(0.8),
                    emptyList(),
                    item(ExerciseCode.ZGIB, base = TestCode.Zs),
                    rest = RestSpec.ActiveRest(),
                ),
                zimski,
            )
        assertNull(b.items[0].note)
        assertEquals(RestKind.ACTIVE_REST, b.restKind)
        fails("invalid_spec", BlockSpec.Myo(emptyList(), emptyList(), ItemSpec(exercise = ExerciseCode.ZGIB)), zimski)
    }

    // ---------------------------------------------------------------------------------------------
    // tekst, test
    // ---------------------------------------------------------------------------------------------

    @Test
    fun `tekst - rehab bez stavki`() {
        val b = expand(BlockSpec.Tekst("Rehab podlaktice", ExerciseCode.REHAB_PODLAKTICE), zimski)
        assertEquals(BlockKind.TEKST, b.kind)
        assertEquals("Rehab podlaktice", b.text)
        assertEquals(0, b.items.size)
        assertEquals("rehab_podlaktice", b.meta[MetaKeys.EXERCISE_CODE]?.jsonPrimitive?.content)
        assertEquals(RestKind.NEMA, b.restKind)
        assertEquals(JsonObject(emptyMap()), expand(BlockSpec.Tekst("x"), zimski).meta)
    }

    @Test
    fun `test - max protokol belezi prethodni rezultat i gumu`() {
        val banded = maxTable(mapOf(TestCode.Z to 12), mapOf(TestCode.Z to "crvena"))
        val b =
            expand(
                BlockSpec.Test(
                    TestCode.Z,
                    ExerciseCode.ZGIB,
                    TestProtocol.MAX,
                    paused = true,
                    rir = 2,
                    text = "Uradi test",
                ),
                banded,
            )
        assertEquals("Test: Zgib", b.label)
        assertEquals(1, b.sets)
        assertEquals(RestKind.NEMA, b.restKind)
        assertNull(b.emomIntervalSec)
        assertEquals("Uradi test", b.text)
        assertEquals(0, b.items.size)
        assertEquals("Z", b.meta[MetaKeys.TEST_CODE]?.jsonPrimitive?.content)
        assertEquals("zgib", b.meta[MetaKeys.EXERCISE_CODE]?.jsonPrimitive?.content)
        assertEquals("max", b.meta[MetaKeys.PROTOCOL]?.jsonPrimitive?.content)
        assertEquals(JsonPrimitive(false), b.meta[MetaKeys.PER_LEG])
        assertEquals(JsonPrimitive(true), b.meta[MetaKeys.PAUSED])
        assertEquals(2, b.meta[MetaKeys.RIR]?.jsonPrimitive?.int)
        assertEquals(12, b.meta[MetaKeys.PREVIOUS]?.jsonPrimitive?.int)
        assertEquals("crvena", b.meta[MetaKeys.BAND]?.jsonPrimitive?.content)
    }

    @Test
    fun `test - bez prethodnog rezultata previous i band su null, paused i rir se ne upisuju`() {
        val b =
            expand(BlockSpec.Test(TestCode.Z, ExerciseCode.ZGIB, TestProtocol.MAX, text = "t"), maxTable(emptyMap()))
        assertEquals(JsonNull, b.meta[MetaKeys.PREVIOUS])
        assertEquals(JsonNull, b.meta[MetaKeys.BAND])
        assertNull(b.meta[MetaKeys.PAUSED])
        assertNull(b.meta[MetaKeys.RIR])
    }

    @Test
    fun `test - beep protokol je EMOM sa intervalom, bez intervala je greska`() {
        val b =
            expand(
                BlockSpec.Test(TestCode.BEEP_Z, ExerciseCode.ZGIB, TestProtocol.BEEP, intervalSec = 60, text = "beep"),
                zimski,
            )
        assertNull(b.sets)
        assertEquals(RestKind.EMOM, b.restKind)
        assertEquals(60, b.emomIntervalSec)
        assertEquals(60, b.meta[MetaKeys.BEEP_INTERVAL_SEC]?.jsonPrimitive?.int)
        fails(
            "invalid_spec",
            BlockSpec.Test(TestCode.BEEP_Z, ExerciseCode.ZGIB, TestProtocol.BEEP, text = "beep"),
            zimski,
        )
        fails(
            "invalid_spec",
            BlockSpec.Test(TestCode.BEEP_Z, ExerciseCode.ZGIB, TestProtocol.BEEP, intervalSec = 0, text = "beep"),
            zimski,
        )
    }

    // ---------------------------------------------------------------------------------------------
    // validacija stavki i maxeva
    // ---------------------------------------------------------------------------------------------

    @Test
    fun `tacno jedno doziranje`() {
        fails("invalid_item", BlockSpec.Ravne(3, ItemSpec(exercise = ExerciseCode.ZGIB), auto), letnji)
        val both = BlockSpec.Ravne(3, ItemSpec(exercise = ExerciseCode.ZGIB, pct = 0.5, fixedReps = 5), auto)
        assertTrue(fails("invalid_item", both, letnji).message.orEmpty().contains("tačno jedno doziranje"))
        fails("invalid_spec", BlockSpec.Ravne(0, ItemSpec(exercise = ExerciseCode.ZGIB, pct = 0.5), auto), letnji)
    }

    @Test
    fun `nedostajuci max baca missing_max`() {
        fails(
            "missing_max",
            BlockSpec.Ravne(3, ItemSpec(exercise = ExerciseCode.NEUTRALNI_ZGIB, pct = 0.5), auto),
            beast,
        )
    }

    @Test
    fun `burpi bez BUR testa je fiksno 5, sa BUR testom racuna se po procentu`() {
        val spec = BlockSpec.Ravne(2, ItemSpec(exercise = ExerciseCode.BURPI, pct = 0.4), RestSpec.Minimalna)
        val without = expand(spec, beast).items[0]
        assertEquals(5, without.reps)
        assertEquals("fiksno 5 (nema BUR testa)", without.note)
        assertNull(without.baseCode)
        val withNote =
            expand(
                BlockSpec.Ravne(2, ItemSpec(exercise = ExerciseCode.BURPI, pct = 0.4, note = "n"), RestSpec.Nema),
                beast,
            )
        assertEquals("n", withNote.items[0].note)
        val tested = maxTable(mapOf(TestCode.BUR to 20))
        assertEquals(8, expand(spec, tested).items[0].reps)
    }

    @Test
    fun `x MAX ima belesku MAX, a zadata beleska ima prednost`() {
        val b = expand(BlockSpec.Ravne(1, ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB, max = true), auto), letnji)
        assertEquals("MAX", b.items[0].note)
        assertEquals(11, b.items[0].reps)
        val noted =
            expand(
                BlockSpec.Ravne(
                    1,
                    ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB, max = true, note = "do otkaza"),
                    auto,
                ),
                letnji,
            )
        assertEquals("do otkaza", noted.items[0].note)
    }

    @Test
    fun `pctFactor pretvara x MAX u procenat faktora`() {
        val b =
            expand(
                BlockSpec.Ravne(1, ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB, max = true, pctFactor = 0.8), auto),
                letnji,
            )
        assertEquals(0.8, b.items[0].pct)
        assertEquals(0.8, b.items[0].plannedPct)
        assertEquals(9, b.items[0].reps)
    }

    // ---------------------------------------------------------------------------------------------
    // modifikatori (TECH 4.4 koraci 6-10)
    // ---------------------------------------------------------------------------------------------

    @Test
    fun `identitet ne menja nista`() {
        val spec = BlockSpec.Ravne(5, item(ExerciseCode.ZGIB, 0.8), auto)
        assertEquals(expand(spec, letnji), expand(spec, letnji, ExpandContext(modifiers = PartialModifiers.NONE)))
        assertEquals(expand(spec, letnji), expand(spec, letnji, ExpandContext(modifiers = IDENTITY_PARTIAL)))
    }

    /** Primer lakat L0 modifikatora (samo za test redosleda): plafon vuce 60%, V 50%, pauza x1.5, propadanje -> uski incline. */
    private val elbowLike =
        PartialModifiers(
            capPct = { q -> if (q.pattern == Pattern.VUCA) minOf(q.pct, 0.6) else q.pct },
            sets = { sets, q ->
                if (Pattern.VUCA in q.patterns) maxOf(2, jsRoundInt(sets * 0.5)) else sets
            },
            peak = { peak, q ->
                if (Pattern.VUCA in q.patterns) jsRoundInt(peak * sqrt(0.5)).toDouble() else peak
            },
            restFactor = { 1.5 },
            substitute = { d: DraftItem, _ ->
                if (d.exercise == ExerciseCode.PROPADANJE) {
                    d.copy(
                        exercise = ExerciseCode.USKI_INCLINE_SKLEK,
                        base = if (d.base == null) null else TestCode.S,
                        pct = d.pct?.let { it * 0.8 },
                        schemeFactor = 0.8,
                        substitutedFrom = ExerciseCode.PROPADANJE,
                    )
                } else {
                    d
                }
            },
        )

    private val elbow = ExpandContext(modifiers = elbowLike)

    @Test
    fun `plafon menja pct a plannedPct ostaje, V menja serije, pauza x1,5`() {
        val b = expand(BlockSpec.Ravne(5, item(ExerciseCode.ZGIB, 0.8), auto), letnji, elbow)
        assertEquals(3, b.sets)
        assertEquals(450, b.restSec)
        assertEquals(0.6, b.items[0].pct)
        assertEquals(0.8, b.items[0].plannedPct)
        assertEquals(27, b.items[0].reps)
    }

    @Test
    fun `MAX pod plafonom postaje ceil plafon x MAX`() {
        val b =
            expand(
                BlockSpec.Ravne(2, ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB, max = true), auto),
                letnji,
                elbow,
            )
        assertEquals(0.6, b.items[0].pct)
        assertEquals(1.0, b.items[0].plannedPct)
        assertEquals(7, b.items[0].reps)
        assertNull(b.items[0].note)
    }

    @Test
    fun `zamena (korak 10) pre ceil-a (korak 11) - propadanje 60 posto P postaje uski incline 48 posto S`() {
        val b = expand(BlockSpec.Ravne(5, item(ExerciseCode.PROPADANJE, 0.6), auto), letnji, elbow)
        val i = b.items[0]
        assertEquals(ExerciseCode.USKI_INCLINE_SKLEK, i.exerciseCode)
        assertEquals(ExerciseCode.PROPADANJE, i.substitutedFrom)
        assertEquals(TestCode.S, i.baseCode)
        assertEquals(86, i.baseValue)
        assertEquals(0.48, i.pct)
        assertEquals(0.6, i.plannedPct)
        assertEquals(42, i.reps)
    }

    @Test
    fun `piramida - vrh x sqrt V i sema zamenjene vezbe x faktor`() {
        val b =
            expand(
                BlockSpec.PiramidaSilazna(
                    PctPeak(0.4),
                    listOf(
                        ItemSpec(exercise = ExerciseCode.SIROKI_NEUTRALNI_ZGIB),
                        ItemSpec(exercise = ExerciseCode.PROPADANJE),
                    ),
                    RestSpec.Do(60),
                ),
                letnji,
                elbow,
            )
        // vrh: min(40%, 60%) x 35 = 14 -> round(14 x 0.707) = 10
        assertEquals(10, b.items[0].repsScheme?.first())
        assertEquals(ExerciseCode.USKI_INCLINE_SKLEK, b.items[1].exerciseCode)
        assertEquals(ExerciseCode.PROPADANJE, b.items[1].substitutedFrom)
        assertEquals(8, b.items[1].repsScheme?.first())
        assertEquals(90, b.restSec)
    }

    @Test
    fun `top back-off, silazne, talas, myo i JR prolaze kroz hook-ove`() {
        val tb =
            expand(
                BlockSpec.TopBackoff(item(ExerciseCode.ZGIB, 0.9, TestCode.Zs), listOf(0.8, 0.7, 0.65), rest = auto),
                letnji,
                elbow,
            )
        assertEquals(listOf(31, 27, 27), tb.items[0].repsScheme)
        val sil =
            expand(
                BlockSpec.Silazne(
                    0.5,
                    0.3,
                    item = ItemSpec(exercise = ExerciseCode.PROPADANJE),
                    rest = RestSpec.Minimalna,
                ),
                zimski,
                elbow,
            )
        assertEquals(ExerciseCode.USKI_INCLINE_SKLEK, sil.items[0].exerciseCode)
        assertEquals(TestCode.S, sil.items[0].baseCode)
        assertEquals(0.24, sil.items[0].pct)
        assertEquals(listOf(26, 23, 20, 17, 14), sil.items[0].repsScheme)
        val talas =
            expand(
                BlockSpec.Talas(
                    listOf(5, 4),
                    listOf(0.2, 0.3),
                    listOf(ItemSpec(exercise = ExerciseCode.ZGIB)),
                    TalasRest(5, RestExtra.One(30)),
                ),
                beast,
                elbow,
            )
        assertEquals(listOf(3, 2), talas.meta.decode<List<Int>>(MetaKeys.GROUPS))
        assertEquals(8, talas.restPerRepSec)
        assertEquals(listOf(117, 149), talas.meta.decode<List<Int>>(MetaKeys.GROUP_REST_SEC))
        val myo =
            expand(
                BlockSpec.Myo(listOf(0.8, 0.7, 0.6, 0.5), listOf(3, 2), item(ExerciseCode.ZGIB, base = TestCode.Zs)),
                zimski,
                elbow,
            )
        assertEquals(2, myo.sets)
        assertEquals(listOf(13, 13), myo.items[0].repsScheme)
        val jr =
            expand(
                BlockSpec.Jr(4, SumPctPeak(0.55), ItemSpec(exercise = ExerciseCode.NEUTRALNI_ZGIB), auto),
                zimski,
                elbow,
            )
        assertEquals(2, jr.sets)
    }

    // ---------------------------------------------------------------------------------------------
    // expandBlocks
    // ---------------------------------------------------------------------------------------------

    @Test
    fun `expandBlocks - pozicije 0 do n-1 i sablon za pauze`() {
        val blocks =
            expandBlocks(
                listOf(
                    BlockSpec.Ravne(4, item(ExerciseCode.ZGIB, 0.6), auto),
                    BlockSpec.Silazne(0.5, 0.3, item = ItemSpec(exercise = ExerciseCode.PROPADANJE), rest = auto),
                ),
                zimski,
                ExpandContext(template = TemplateId.ZIMSKI, position = 9),
            )
        assertEquals(
            listOf(Triple(0, RestKind.FIKSNA, 120), Triple(1, RestKind.MINIMALNA, null)),
            blocks.map { Triple(it.position, it.restKind, it.restSec) },
        )
        assertEquals(emptyList<GeneratedBlock>(), expandBlocks(emptyList(), zimski))
    }

    @Test
    fun `meta ima kljuceve samo za ono sto je blok upisao`() {
        val b = expand(BlockSpec.Ravne(5, item(ExerciseCode.ZGIB, 0.6), RestSpec.Fiksna(120, 150)), letnji)
        assertEquals(setOf(MetaKeys.REST_MAX_SEC), b.meta.keys)
    }

    companion object {
        /** Isti skup kao identitet: svi hook-ovi zadati, svaki vraca ulaz. */
        private val IDENTITY_PARTIAL =
            PartialModifiers(
                capPct = { it.pct },
                sets = { n, _ -> n },
                peak = { p, _ -> p },
                restFactor = { 1.0 },
                substitute = { d, _ -> d },
            )
    }
}
