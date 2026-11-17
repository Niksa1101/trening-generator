package dev.trening.engine.blocks

import dev.trening.engine.bases.maxTable
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FixedPeak
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.blockKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Dispatcher `expandBlock` pokriva svaku vrstu bloka (iscrpan `when` nad `BlockSpec`). Jednostavne vrste daju blok
 * svoje vrste; slozene (T037) bacaju `NotImplementedError("T037")` dok ih T037 ne popuni.
 */
class BlocksDispatcherTest {
    private val maxes = maxTable(mapOf(TestCode.Z to 20, TestCode.AZ to 5, TestCode.P to 30, TestCode.S to 40))
    private val zgib = ItemSpec(exercise = ExerciseCode.ZGIB, pct = 0.5)
    private val rest = RestSpec.Fiksna(60)

    /** Po jedan primer za svaku vrstu bloka, kljuc je `BlockKind`. */
    private val specs: Map<BlockKind, BlockSpec> =
        listOf(
            BlockSpec.Ravne(3, zgib, rest),
            BlockSpec.TopBackoff(zgib, listOf(0.4), rest = rest),
            BlockSpec.Superset(3, listOf(zgib), rest),
            BlockSpec.Kompleks(3, listOf(zgib), rest),
            BlockSpec.Silazne(0.5, 0.3, item = ItemSpec(exercise = ExerciseCode.ZGIB), rest = rest),
            BlockSpec.PiramidaSilazna(FixedPeak(3), listOf(ItemSpec(exercise = ExerciseCode.ZGIB)), rest),
            BlockSpec.PiramidaPuna(FixedPeak(3), listOf(ItemSpec(exercise = ExerciseCode.ZGIB)), rest),
            BlockSpec.Lestvica(FixedPeak(3), items = listOf(ItemSpec(exercise = ExerciseCode.ZGIB)), rest = rest),
            BlockSpec.Emom(30, 4, listOf(zgib)),
            BlockSpec.Talas(
                listOf(2),
                listOf(0.3),
                listOf(ItemSpec(exercise = ExerciseCode.ZGIB)),
                dev.trening.engine.model
                    .TalasRest(5),
            ),
            BlockSpec.Tempo(dev.trening.engine.model.TempoCode.T30X0, 3, zgib, rest),
            BlockSpec.Myo(listOf(0.5), listOf(2), ItemSpec(exercise = ExerciseCode.ZGIB)),
            BlockSpec.Jr(2, FixedPeak(3), ItemSpec(exercise = ExerciseCode.ZGIB), rest),
            BlockSpec.Ladder(2, FixedPeak(3), ItemSpec(exercise = ExerciseCode.ZGIB), rest),
            BlockSpec.Kruzni(2, listOf(zgib)),
            BlockSpec.ActiveRest("lagano"),
            BlockSpec.Abs(1, 2, listOf(zgib)),
            BlockSpec.Hiit(1, 2, listOf(zgib)),
            BlockSpec.Tekst("tekst"),
            BlockSpec.ThBh(
                2,
                dev.trening.engine.model.HoldCode.TH,
                5,
                0.5,
                0.3,
                item = ItemSpec(exercise = ExerciseCode.ZGIB),
                rest = rest,
            ),
            BlockSpec.Penalty(0.5, 0.3, item = ItemSpec(exercise = ExerciseCode.ZGIB), penalty = zgib, rest = rest),
            BlockSpec.Test(TestCode.Z, ExerciseCode.ZGIB, dev.trening.engine.model.TestProtocol.MAX, text = "test"),
        ).associateBy { it.blockKind }

    private val pending =
        setOf(
            BlockKind.SUPERSET,
            BlockKind.KOMPLEKS,
            BlockKind.EMOM,
            BlockKind.KRUZNI,
            BlockKind.ACTIVE_REST,
            BlockKind.TH_BH,
            BlockKind.PENALTY,
            BlockKind.ABS,
            BlockKind.HIIT,
        )

    @Test
    fun `primeri pokrivaju svaku vrstu bloka`() {
        assertEquals(BlockKind.entries.toSet(), specs.keys)
        assertEquals(pending, BlocksParityTest.PENDING_KINDS)
    }

    @Test
    fun `jednostavne vrste daju blok svoje vrste`() {
        for (kind in BlockKind.entries.filter { it !in pending }) {
            val block = expandBlock(checkNotNull(specs[kind]), maxes)
            assertEquals(kind, block.kind, kind.code)
            assertEquals(0, block.position, kind.code)
        }
    }

    @Test
    fun `slozene vrste bacaju NotImplementedError T037`() {
        for (kind in pending) {
            val e =
                assertThrows(
                    NotImplementedError::class.java,
                    { expandBlock(checkNotNull(specs[kind]), maxes) },
                    kind.code,
                )
            assertTrue(e.message.orEmpty().contains("T037"), kind.code)
        }
    }
}
