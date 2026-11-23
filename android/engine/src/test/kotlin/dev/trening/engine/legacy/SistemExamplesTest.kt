package dev.trening.engine.legacy

import dev.trening.engine.bases.maxTable
import dev.trening.engine.blocks.expandBlock
import dev.trening.engine.blocks.expandBlocks
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseCode.APSOLUTNI_ZGIB
import dev.trening.engine.model.ExerciseCode.AUSTRALIJSKI_ZGIB
import dev.trening.engine.model.ExerciseCode.BURPI
import dev.trening.engine.model.ExerciseCode.BURPI_SA_SKLEKOM
import dev.trening.engine.model.ExerciseCode.INCLINE_SKLEK
import dev.trening.engine.model.ExerciseCode.NEUTRALNI_ZGIB
import dev.trening.engine.model.ExerciseCode.PROPADANJE
import dev.trening.engine.model.ExerciseCode.PROPADANJE_NA_SIPCI
import dev.trening.engine.model.ExerciseCode.ZGIB
import dev.trening.engine.model.ExpandContext
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.TalasRest
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestCode
import dev.trening.engine.templates.Templates
import dev.trening.engine.testing.Golden
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory

@Golden
class SistemExamplesTest {
    @TestFactory
    fun `Sistem 10 block 1 day 1`(): List<DynamicTest> =
        listOf(Triple(2, 5, 18 to 12), Triple(3, 4, 21 to 14)).map { (week, sets, dose) ->
            DynamicTest.dynamicTest("nedelja $week: $sets x ${dose.first} P i $sets x ${dose.second} Z") {
                val template = TemplateId.LETNJI
                val day =
                    Templates
                        .getTemplate(template)
                        .single { it.index == week }
                        .days
                        .first()
                val maxes = maxTable(mapOf(TestCode.AZ to 5, TestCode.P to 30, TestCode.Z to 20))
                val byExercise =
                    expandBlocks(day.blocks.filter { it is BlockSpec.Ravne }, maxes, ExpandContext(template = template))
                        .associateBy { it.items.single().exerciseCode }
                val push = byExercise.getValue(PROPADANJE)
                val pull = byExercise.getValue(ZGIB)
                assertEquals(sets, push.sets)
                assertEquals(sets, pull.sets)
                assertEquals(dose.first, push.items.single().reps)
                assertEquals(dose.second, pull.items.single().reps)
            }
        }

    @TestFactory
    fun `Sistem 11 validation examples`(): List<DynamicTest> {
        val wave = listOf(0.2, 0.3, 0.4, 0.5, 0.6)
        val fixed = RestSpec.Fiksna(300)
        val set = { count: Int, item: ItemSpec -> BlockSpec.Ravne(count, item, fixed) }
        val cases =
            listOf(
                Example(
                    "Letnji D10",
                    BlockSpec.Superset(6, listOf(at(ZGIB, 0.4), at(PROPADANJE, 0.4)), fixed),
                    mapOf(TestCode.Z to 45, TestCode.P to 60),
                    doses(18, 24),
                ),
                Example(
                    "Letnji D13",
                    BlockSpec.Emom(30, 12, listOf(at(AUSTRALIJSKI_ZGIB, 0.2))),
                    mapOf(TestCode.A to 50),
                    doses(10),
                ),
                Example("Letnji D29", set(4, at(ZGIB, 0.9)), mapOf(TestCode.Z to 45), doses(41)),
                Example("Letnji D36", set(1, at(PROPADANJE, 0.9, TestCode.Ps)), mapOf(TestCode.Ps to 70), doses(63)),
                Example("Beast D10 zgib", set(3, at(ZGIB, 0.7)), mapOf(TestCode.Z to 43), doses(31)),
                Example(
                    "Beast D10 neutralni",
                    set(4, at(NEUTRALNI_ZGIB, 0.6, TestCode.Z)),
                    mapOf(TestCode.Z to 43),
                    doses(26),
                ),
                Example(
                    "Beast D22",
                    BlockSpec.Talas(
                        List(5) {
                            1
                        },
                        wave,
                        listOf(
                            ItemSpec(APSOLUTNI_ZGIB, fixedReps = 1),
                            ItemSpec(PROPADANJE_NA_SIPCI),
                        ),
                        TalasRest(5),
                    ),
                    mapOf(TestCode.AZ to 7, TestCode.P to 60),
                    listOf(listOf(1), listOf(12, 18, 24, 30, 36)),
                ),
                Example(
                    "Beast D43",
                    BlockSpec.Talas(List(5) { 1 }, wave, listOf(ItemSpec(ZGIB)), TalasRest(5)),
                    mapOf(TestCode.Z to 43),
                    listOf(listOf(9, 13, 18, 22, 26)),
                ),
                Example(
                    "Beast D25",
                    BlockSpec.Emom(60, 8, listOf(at(BURPI, 0.25), at(BURPI_SA_SKLEKOM, 0.2))),
                    mapOf(TestCode.BUR to 22),
                    doses(6, 5),
                ),
                Example(
                    "Zimski D8",
                    BlockSpec.Silazne(0.5, 0.3, item = ItemSpec(PROPADANJE), rest = RestSpec.Minimalna),
                    mapOf(TestCode.P to 40),
                    listOf(listOf(20, 18, 16, 14, 12)),
                ),
                Example(
                    "Zimski D22",
                    BlockSpec.TopBackoff(at(ZGIB, 0.8, TestCode.Zs), listOf(0.7, 0.6), TestCode.Zs, fixed),
                    mapOf(TestCode.Zs to 21),
                    listOf(listOf(17, 15, 13)),
                ),
                Example("Zimski D18", set(4, at(INCLINE_SKLEK, 0.65)), mapOf(TestCode.S to 58), doses(38)),
            )
        return cases.map { case ->
            DynamicTest.dynamicTest(case.name) {
                val block = expandBlock(case.spec, maxTable(case.maxes))
                assertEquals(case.expected, block.items.map { it.repsScheme ?: listOf(checkNotNull(it.reps)) })
            }
        }
    }

    private fun at(
        exercise: ExerciseCode,
        pct: Double,
        base: TestCode? = null,
    ): ItemSpec = ItemSpec(exercise = exercise, base = base, pct = pct)

    private fun doses(vararg reps: Int): List<List<Int>> = reps.map { listOf(it) }

    private data class Example(
        val name: String,
        val spec: BlockSpec,
        val maxes: Map<TestCode, Int>,
        val expected: List<List<Int>>,
    )
}
