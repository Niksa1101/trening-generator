package dev.trening.engine.blocks

import dev.trening.engine.bases.maxTable
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExpandContext
import dev.trening.engine.model.HoldCode
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.PartialModifiers
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.descending
import dev.trening.engine.model.holds
import dev.trening.engine.model.isPlaceholder
import dev.trening.engine.model.metaOf
import dev.trening.engine.model.penalty
import dev.trening.engine.model.setFormulas
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Preostale grane `web/tests/engine/blocks.test.ts`: slozeni blokovi i MAXXING. */
class BlocksComplexTest {
    private val letnji =
        maxTable(
            mapOf(TestCode.Z to 45, TestCode.P to 60, TestCode.Zs to 51, TestCode.Ps to 70, TestCode.S to 86),
        )
    private val beast =
        maxTable(
            mapOf(TestCode.Z to 43, TestCode.P to 60, TestCode.S to 83, TestCode.B to 30),
        )
    private val zimski =
        maxTable(
            mapOf(TestCode.Z to 16, TestCode.Zs to 21, TestCode.P to 40, TestCode.S to 58, TestCode.B to 30),
        )
    private val auto = RestSpec.Auto

    private fun fail(
        spec: BlockSpec,
        maxes: MaxTable = zimski,
    ): EngineException = assertThrows(EngineException::class.java) { expandBlock(spec, maxes) }

    @Test
    fun `superset i kompleks koriste sve stavke, oznake i zadatu pauzu`() {
        val items =
            listOf(
                ItemSpec(ExerciseCode.BUGARSKI_CUCANJ, pct = 0.4),
                ItemSpec(ExerciseCode.WALL_SIT, durationSec = 60),
                ItemSpec(ExerciseCode.SKOK_ISKORAK, pct = 0.35, perLeg = false),
            )
        val superset = expandBlock(BlockSpec.Superset(5, items, RestSpec.Fiksna(60, 90)), beast)
        assertEquals("Superset ×5", superset.label)
        assertEquals(listOf(12, null, 11), superset.items.map { it.reps })
        assertEquals(60, superset.items[1].durationSec)
        assertEquals(90, superset.meta[MetaKeys.REST_MAX_SEC]?.jsonPrimitive?.int)
        val complex =
            expandBlock(
                BlockSpec.Kompleks(
                    7,
                    listOf(
                        ItemSpec(ExerciseCode.ZGIB, base = TestCode.Zs, pct = 0.4),
                        ItemSpec(ExerciseCode.PROPADANJE, base = TestCode.Ps, pct = 0.3),
                        ItemSpec(ExerciseCode.INCLINE_SKLEK, pct = 0.25),
                    ),
                    auto,
                ),
                letnji,
            )
        assertEquals("Kompleks ×7", complex.label)
        assertEquals(listOf(21, 21, 22), complex.items.map { it.reps })
        assertEquals(120, complex.restSec)
        assertEquals(180, complex.meta[MetaKeys.REST_MAX_SEC]?.jsonPrimitive?.int)
        assertEquals("invalid_spec", fail(BlockSpec.Superset(2, emptyList(), auto)).code)
    }

    @Test
    fun `emom par i burpi bez testa`() {
        val pair =
            expandBlock(
                BlockSpec.Emom(
                    45,
                    15,
                    listOf(ItemSpec(ExerciseCode.ZGIB, pct = 0.2), ItemSpec(ExerciseCode.PROPADANJE, pct = 0.2)),
                ),
                letnji,
            )
        assertEquals("EMOM 45s × 15", pair.label)
        assertEquals(15, pair.sets)
        assertEquals(RestKind.EMOM, pair.restKind)
        assertEquals(45, pair.emomIntervalSec)
        assertEquals(listOf(9, 12), pair.items.map { it.reps })
        val burpi =
            expandBlock(
                BlockSpec.Emom(60, 8, listOf(ItemSpec(ExerciseCode.BURPI_SA_SKLEKOM, pct = 0.2))),
                beast,
            ).items.single()
        assertEquals(5, burpi.reps)
        assertNull(burpi.baseCode)
        assertEquals("fiksno 5 (nema BUR testa)", burpi.note)
        assertEquals("invalid_spec", fail(BlockSpec.Emom(30, 12, emptyList())).code)
        assertEquals("invalid_spec", fail(BlockSpec.Emom(0, 12, listOf(ItemSpec(ExerciseCode.ZGIB, pct = 0.2)))).code)
    }

    @Test
    fun `emom offseti daju semu i formule po krugu, V skracuje kraj`() {
        val spec =
            BlockSpec.Emom(
                60,
                3,
                listOf(ItemSpec(ExerciseCode.ZGIB, pct = 0.3), ItemSpec(ExerciseCode.SKLEK, fixedReps = 5)),
                roundOffsets = listOf(0.0, -0.05, -0.1),
            )
        val modified =
            expandBlock(
                spec,
                zimski,
                ExpandContext(modifiers = PartialModifiers(sets = { _, _ -> 2 }, restFactor = { 1.5 })),
            )
        assertEquals(2, modified.sets)
        assertEquals(90, modified.emomIntervalSec)
        assertEquals(listOf(5, 4), modified.items[0].repsScheme)
        assertEquals(5, modified.items[1].reps)
        assertEquals(
            2,
            modified.meta.setFormulas
                ?.get("0")
                ?.size,
        )
        assertEquals(2, modified.meta[MetaKeys.ROUND_OFFSETS]?.jsonArray?.size)
        val badLength = spec.copy(roundOffsets = listOf(0.0))
        assertTrue(fail(badLength).message.orEmpty().contains("roundOffsets"))
        val negative = spec.copy(roundOffsets = listOf(0.0, -0.5, 0.0))
        assertTrue(fail(negative).message.orEmpty().contains("< 0"))
    }

    @Test
    fun `MAXXING kruzni EMOM opada po krugu i cuva circuit meta`() {
        val block =
            expandBlock(
                BlockSpec.Emom(
                    intervalSec = 60,
                    rounds = 5,
                    items = listOf(ItemSpec(ExerciseCode.ZGIB, pct = 0.55)),
                    roundOffsets = listOf(0.0, -0.05, -0.1, -0.15, -0.2),
                    meta = metaOf("circuit" to JsonPrimitive(true)),
                ),
                zimski,
            )
        assertEquals(listOf(9, 8, 8, 7, 6), block.items.single().repsScheme)
        assertEquals(JsonPrimitive(true), block.meta["circuit"])
        assertEquals(
            5,
            block.meta.setFormulas
                ?.get("0")
                ?.size,
        )
    }

    @Test
    fun `kruzni i ABS HIIT izracunavaju stavke a placeholder ostaje prazan`() {
        val circle =
            expandBlock(
                BlockSpec.Kruzni(
                    4,
                    listOf(
                        ItemSpec(ExerciseCode.BUGARSKI_CUCANJ, pct = 0.35),
                        ItemSpec(ExerciseCode.WALL_SIT, durationSec = 45),
                    ),
                ),
                beast,
            )
        assertEquals("Kružni ×4", circle.label)
        assertEquals(RestKind.MINIMALNA, circle.restKind)
        assertEquals(listOf(11, null), circle.items.map { it.reps })
        val abs =
            expandBlock(
                BlockSpec.Abs(
                    2,
                    3,
                    listOf(
                        ItemSpec(ExerciseCode.CRUNCH, fixedReps = 20),
                        ItemSpec(ExerciseCode.PLANK_PODLAKTICE, durationSec = 40),
                    ),
                ),
                beast,
            )
        assertEquals("ABS 2", abs.label)
        assertEquals(2, abs.meta[MetaKeys.LEVEL]?.jsonPrimitive?.int)
        val hiit =
            expandBlock(
                BlockSpec.Hiit(
                    1,
                    8,
                    listOf(ItemSpec(ExerciseCode.JUMPING_JACKS), ItemSpec(ExerciseCode.BURPI, fixedReps = 5)),
                    workSec = 30,
                    restSec = 30,
                ),
                beast,
            )
        assertEquals("HIIT 1", hiit.label)
        assertEquals(listOf(30, null), hiit.items.map { it.durationSec })
        assertEquals(listOf(null, 5), hiit.items.map { it.reps })
        assertEquals(30, hiit.restSec)
        assertEquals(30, hiit.meta[MetaKeys.WORK_SEC]?.jsonPrimitive?.int)
        for (spec in listOf(BlockSpec.Abs(3, 2, emptyList()), BlockSpec.Hiit(1, 2, emptyList()))) {
            val placeholder = spec.copyWithPlaceholder()
            val out = expandBlock(placeholder, beast)
            assertTrue(out.meta.isPlaceholder)
            assertTrue(out.items.isEmpty())
            assertNull(out.sets)
        }
        assertEquals("invalid_spec", fail(BlockSpec.Kruzni(2, emptyList())).code)
        assertEquals("invalid_spec", fail(BlockSpec.Abs(2, 2, emptyList())).code)
    }

    private fun BlockSpec.copyWithPlaceholder(): BlockSpec =
        when (this) {
            is BlockSpec.Abs ->
                copy(
                    meta =
                        metaOf(MetaKeys.PLACEHOLDER to JsonPrimitive(true)),
                )
            is BlockSpec.Hiit ->
                copy(
                    meta =
                        metaOf(MetaKeys.PLACEHOLDER to JsonPrimitive(true)),
                )
            else -> error("Samo ABS/HIIT")
        }

    @Test
    fun `active rest nosi semu ili samo tekst`() {
        val withScheme =
            expandBlock(
                BlockSpec.ActiveRest("čučanj 6-5-4-3-2-1 u 120s", ExerciseCode.CUCANJ, listOf(6, 5, 4, 3, 2, 1), 120),
                zimski,
            )
        assertEquals(RestKind.ACTIVE_REST, withScheme.restKind)
        assertEquals(120, withScheme.restSec)
        assertEquals("Active rest", withScheme.label)
        assertEquals(listOf(6, 5, 4, 3, 2, 1), withScheme.items.single().repsScheme)
        val text = expandBlock(BlockSpec.ActiveRest("N 5-4-3-2-1 dovoljno"), zimski)
        assertTrue(text.items.isEmpty())
        assertNull(text.restSec)
    }

    @Test
    fun `TH BH i penalty koriste silazni helper i cuvaju meta`() {
        val blocks =
            expandBlocks(
                listOf(
                    BlockSpec.ThBh(2, HoldCode.BH, 3, 0.3, 0.1, item = ItemSpec(ExerciseCode.ZGIB), rest = auto),
                    BlockSpec.Penalty(
                        1.1,
                        0.9,
                        stepPct = 0.1,
                        item = ItemSpec(ExerciseCode.ZGIB, base = TestCode.Zs),
                        penalty = ItemSpec(ExerciseCode.SKLEK, fixedReps = 10),
                        rest = auto,
                    ),
                ),
                zimski,
                ExpandContext(template = TemplateId.ZIMSKI),
            )
        val th = blocks[0]
        val pen = blocks[1]
        assertEquals(180, th.restSec)
        assertEquals(2, th.sets)
        assertEquals(listOf(6, 5, 4, 3, 2), th.items.single().repsScheme)
        assertEquals("6 + 3s BH + 5 + 3s BH + 4 + 3s BH + 3 + 3s BH + 2", th.items.single().note)
        assertEquals(HoldCode.BH, th.meta.holds?.code)
        assertEquals(120, pen.restSec)
        assertEquals(listOf(25, 22, 19), pen.items[0].repsScheme)
        assertEquals(1, pen.meta.penalty?.position)
        assertEquals("kaznena serija, posle svakog sečenja", pen.items[1].note)
        assertEquals(3, pen.sets)
        assertEquals(0.9, pen.meta.descending?.pBottom)
        assertEquals(
            "invalid_spec",
            fail(BlockSpec.ThBh(0, HoldCode.TH, 5, 0.3, 0.1, item = ItemSpec(ExerciseCode.ZGIB), rest = auto)).code,
        )
    }
}
