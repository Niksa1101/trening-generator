package dev.trening.engine.recovery

import dev.trening.engine.bases.maxTable
import dev.trening.engine.blocks.expandBlock
import dev.trening.engine.injury.PhaseCaps
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.HoldCode
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.setFormulas
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.testing.Property
import dev.trening.engine.validation.validatePlan
import dev.trening.engine.week.BudgetLimits
import dev.trening.engine.week.limitBudget
import io.kotest.common.ExperimentalKotest
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.ShrinkingMode
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

@OptIn(ExperimentalKotest::class)
class RecoveryTest {
    private val config = RuleConfigs.current
    private val date = LocalDate.of(2026, 11, 17)

    private fun item(
        reps: Int = 10,
        exercise: ExerciseCode = ExerciseCode.AUSTRALIJSKI_ZGIB,
        pct: Double? = null,
        base: Int? = null,
    ) = GeneratedItem(
        position = 0,
        exerciseCode = exercise,
        baseValue = base,
        pct = pct,
        plannedPct = pct,
        reps = reps,
        perLeg = false,
    )

    private fun block(
        sets: Int = 5,
        item: GeneratedItem = item(),
        kind: BlockKind = BlockKind.RAVNE,
        position: Int = 0,
    ) = GeneratedBlock(
        position = position,
        kind = kind,
        sets = sets,
        restKind = RestKind.FIKSNA,
        restSec = 60,
        items = listOf(item),
    )

    private fun week(
        index: Int = 4,
        vararg blocks: GeneratedBlock,
    ) = WeekDraft(
        weekIndex = index,
        weekKind = WeekKind.TRENING,
        templateWeek = index,
        days =
            listOf(
                DraftDay(
                    date = date,
                    weekIndex = index,
                    weekKind = WeekKind.TRENING,
                    dayType = DayType.UPPER,
                    templateWeek = index,
                    blocks = blocks.toList(),
                ),
            ),
    )

    private fun phase(
        type: RecoveryPhaseType = RecoveryPhaseType.PLANNED_DELOAD,
        elbow: Boolean = false,
        limits: RecoveryLimits = RecoveryLimits(),
        id: String = "final",
    ) = RecoveryPhase(id, type, date, date.plusDays(6), limits, elbow)

    private fun actual(block: GeneratedBlock) = ExecutedWeek(week(3, block), true, true, true)

    private fun thBh(
        sets: Int,
        position: Int = 0,
    ) = block(sets, item().copy(reps = null, repsScheme = listOf(4, 3, 2)), BlockKind.TH_BH, position)

    @Test
    fun `deload keeps two whole TH BH sets within eighteen reps`() {
        val result =
            shapeRecoveryWeek(
                week(4, thBh(3)),
                listOf(phase()),
                listOf(actual(block(sets = 3))),
                SafetyConstraints(),
                config,
            )
        val shaped =
            requireNotNull(result.week)
                .days
                .single()
                .blocks
                .single()
        assertEquals(2, shaped.sets)
        assertEquals(listOf(4, 3, 2), shaped.items.single().repsScheme)
        assertTrue(result.modifications.any { it.before?.sets == 3 && it.after?.sets == 2 })
    }

    @Test
    fun `multipart history and both blocks share the same deload budget`() {
        val result =
            shapeRecoveryWeek(
                week(4, thBh(1), thBh(2, position = 1), thBh(1, position = 2)),
                listOf(phase()),
                listOf(actual(thBh(5))),
                SafetyConstraints(),
                config,
            )
        val blocks = requireNotNull(result.week).days.single().blocks
        assertEquals(listOf(1, 2), blocks.map { it.sets })
        assertEquals(27, blocks.sumOf { requireNotNull(it.sets) * requireNotNull(it.items.single().repsScheme).sum() })
        assertTrue(result.modifications.any { it.target.blockIndex == 2 && it.after == null })
    }

    @Test
    fun `recovery budget and validator preserve executable structure across the pipeline`() {
        val maxes = maxTable(mapOf(TestCode.Z to 20, TestCode.A to 20))
        val thBh =
            expandBlock(
                BlockSpec.ThBh(
                    2,
                    HoldCode.TH,
                    5,
                    0.2,
                    0.1,
                    item = ItemSpec(ExerciseCode.AUSTRALIJSKI_ZGIB),
                    rest = RestSpec.Auto,
                ),
                maxes,
            )
        val emom =
            expandBlock(
                BlockSpec.Emom(90, 2, listOf(ItemSpec(ExerciseCode.ZGIB, pct = 0.4)), roundOffsets = listOf(0.0, 0.1)),
                maxes,
            ).copy(position = 2)
        val history =
            week(3, thBh.copy(sets = 5), emom.copy(sets = 4, items = listOf(item(exercise = ExerciseCode.ZGIB))))
        val planned =
            week(
                4,
                thBh.copy(items = listOf(thBh.items.single().copy(loadG = 5_000))),
                thBh.copy(position = 1),
                emom,
            )

        fun assess(
            blocks: List<GeneratedBlock>,
            rounds: List<Int>,
        ) {
            assertEquals(listOf(2, 1, 2), blocks.map { it.sets })
            val multipart = blocks.filter { it.kind == BlockKind.TH_BH }
            assertTrue(multipart.all { it.items.single().repsScheme == listOf(4, 3, 2) })
            assertEquals(
                27,
                multipart.sumOf {
                    requireNotNull(it.sets) *
                        requireNotNull(it.items.single().repsScheme).sum()
                },
            )
            assertEquals(
                rounds,
                blocks
                    .last()
                    .items
                    .single()
                    .repsScheme,
            )
            assertEquals(
                2,
                blocks
                    .last()
                    .meta.setFormulas
                    ?.get("0")
                    ?.size,
            )
        }
        val recovery =
            shapeRecoveryWeek(
                planned,
                listOf(phase()),
                listOf(ExecutedWeek(history, true, true, true)),
                SafetyConstraints(),
                config,
            )
        val shaped = requireNotNull(recovery.week)
        assess(shaped.days.single().blocks, listOf(8, 10))
        assertTrue(
            recovery.modifications.any { it.target.blockIndex == 1 && it.before?.sets == 2 && it.after?.sets == 1 },
        )

        val budget = limitBudget(shaped, BudgetLimits(history, previousTolerated = true, missedWeek = true), config)
        assess(
            budget.draft.days
                .single()
                .blocks,
            listOf(8, 10),
        )
        assertEquals(
            27,
            budget.report.weekly.byExercise
                .getValue(ExerciseCode.AUSTRALIJSKI_ZGIB)
                .reps,
        )
        assertNull(
            budget.draft.days
                .single()
                .blocks
                .first()
                .items
                .single()
                .loadG,
        )
        assertTrue(budget.modifications.any { it.before?.loadG == 5_000 && it.after?.loadG == null })

        val validated =
            validatePlan(
                PlanDraft(budget.draft.days, budget.draft.modifications),
                SafetyConstraints(phaseCaps = PhaseCaps(pullPct = 0.45)),
                config,
            )
        assess(
            validated.draft.days
                .single()
                .blocks,
            listOf(8, 9),
        )
        assertEquals(
            listOf(0.4, 0.45),
            validated.draft.days
                .single()
                .blocks
                .last()
                .meta.setFormulas
                ?.get("0")
                ?.map { it.pct },
        )
        assertTrue(
            validated.modifications.any {
                it.before?.repsScheme == listOf(8, 10) &&
                    it.after?.repsScheme == listOf(8, 9)
            },
        )
    }

    @Test
    fun `planirani deload uzima poslednju reprezentativnu stvarno tolerisanu nedelju`() {
        val draft = week(4, block(sets = 9))
        val history =
            listOf(
                actual(block(sets = 5)),
                ExecutedWeek(week(4, block(sets = 30)), completed = false, tolerated = false, representative = false),
            )
        val out = shapeRecoveryWeek(draft, listOf(phase()), history, SafetyConstraints(), config)
        val shaped = requireNotNull(out.week)
        val result =
            shaped.days
                .single()
                .blocks
                .single()
        val units = requireNotNull(result.sets) * requireNotNull(result.items.single().reps)
        assertTrue(units in 25..35)
        assertEquals(RecoveryDisposition.APPLIED, out.disposition)
        assertTrue(out.modifications.all { it.stage == PipelineStage.RECOVERY })
        assertEquals(out.modifications, shaped.modifications)
    }

    @Test
    fun `AT06 L0 lakat deload ostaje strozi od L1 i ne menja stvarnu fazu`() {
        val baseline = week(4, block(sets = 5, item = item(reps = 4, pct = 0.8, base = 10)))
        val original = baseline.copy(days = baseline.days.map { it.copy(elbowPhase = ElbowPhase.L0) })
        val safety =
            SafetyConstraints(
                elbowPhase = ElbowPhase.L0,
                phaseCaps = PhaseCaps(pullPct = 0.6, pullVolumeFactor = 0.5),
                tolerated =
                    listOf(
                        ToleratedVolume(ExerciseCode.AUSTRALIJSKI_ZGIB, repsPerSet = 3, totalPerSession = 12),
                    ),
            )
        val out =
            shapeRecoveryWeek(
                original,
                listOf(phase(RecoveryPhaseType.INJURY_DELOAD, elbow = true)),
                listOf(actual(block(sets = 5, item = item(reps = 4)))),
                safety,
                config,
            )
        val result =
            requireNotNull(out.week)
                .days
                .single()
                .blocks
                .single()
        assertEquals(ElbowPhase.L0, requireNotNull(out.week).days.single().elbowPhase)
        assertTrue(requireNotNull(result.sets) * requireNotNull(result.items.single().reps) <= 10)
        assertTrue(requireNotNull(result.items.single().reps) <= 3)
        assertEquals(0.6, result.items.single().pct)
        assertEquals(2, result.items.single().targetRir)
    }

    @Test
    fun `AT06 i bez popunjenih PhaseCaps koristi stvarni L0 kao plafon`() {
        val source = block(sets = 5, item = item(reps = 9, pct = 0.9, base = 10))
        val draft = week(4, source)
        val out =
            shapeRecoveryWeek(
                draft,
                listOf(phase(RecoveryPhaseType.INJURY_DELOAD, elbow = true)),
                listOf(actual(source)),
                SafetyConstraints(elbowPhase = ElbowPhase.L0),
                config,
            )
        val result =
            requireNotNull(out.week)
                .days
                .single()
                .blocks
                .single()
        assertEquals(0.6, result.items.single().pct)
        assertTrue(requireNotNull(result.sets) * requireNotNull(result.items.single().reps) <= 22)
    }

    @Test
    fun `AT20 preklopljeni deload daje jednu fazu i plafon po dimenziji`() {
        val a = phase(limits = RecoveryLimits(volumeFraction = 0.6, maxSets = 4, minRestSec = 90))
        val b =
            phase(
                RecoveryPhaseType.INJURY_DELOAD,
                elbow = true,
                limits = RecoveryLimits(volumeFraction = 0.5, maxSets = 2, maxPct = 0.7, minRestSec = 120),
                id = "elbow",
            )
        val merged = mergeRecoveryPhases(listOf(b, a)).single()
        assertEquals("elbow", merged.id)
        assertEquals(listOf("final"), merged.mergedIds)
        assertEquals(RecoveryPhaseType.INJURY_DELOAD, merged.type)
        assertEquals(0.5, merged.limits.volumeFraction)
        assertEquals(2, merged.limits.maxSets)
        assertEquals(0.7, merged.limits.maxPct)
        assertEquals(120, merged.limits.minRestSec)
        val out =
            shapeRecoveryWeek(week(4, block()), listOf(a, b), listOf(actual(block())), SafetyConstraints(), config)
        assertEquals(1, requireNotNull(out.phase).mergedIds.size)
        val result =
            requireNotNull(out.week)
                .days
                .single()
                .blocks
                .single()
        assertEquals(2, result.sets)
        assertTrue(requireNotNull(result.restSec) >= 120)
    }

    @Test
    fun `taper smanjuje volumen i izbacuje hard intervale a los oporavak ga odlaže`() {
        val normal = block(sets = 5)
        val hiit = block(sets = 3, kind = BlockKind.HIIT, position = 1)
        val draft = week(4, normal, hiit)
        val out =
            shapeRecoveryWeek(
                draft,
                listOf(phase(RecoveryPhaseType.TAPER)),
                listOf(actual(normal)),
                SafetyConstraints(),
                config,
            )
        val result = requireNotNull(out.week).days.single().blocks
        assertEquals(1, result.size)
        assertTrue(
            requireNotNull(
                result
                    .single()
                    .items
                    .single()
                    .reps,
            ) < 10,
        )
        assertTrue(out.modifications.any { it.action.code == "remove_block" })
        assertEquals(
            RecoveryDisposition.POSTPONED,
            shapeRecoveryWeek(
                draft,
                listOf(phase(RecoveryPhaseType.TAPER)),
                listOf(actual(normal)),
                SafetyConstraints(),
                config,
                taperAllowed = false,
            ).disposition,
        )
        assertNull(
            shapeRecoveryWeek(
                draft,
                listOf(phase(RecoveryPhaseType.TAPER)),
                listOf(actual(normal)),
                SafetyConstraints(hardStop = true),
                config,
            ).week,
        )
    }

    @Test
    fun `bez stvarnog tolerisanog oslonca deload se ne objavljuje`() {
        val draft = week(4, block())
        val out =
            shapeRecoveryWeek(
                draft,
                listOf(phase()),
                listOf(ExecutedWeek(week(3, block(sets = 99)), true, false, true)),
                SafetyConstraints(),
                config,
            )
        assertNull(out.week)
        assertEquals(RecoveryDisposition.NEEDS_TOLERATED_WEEK, out.disposition)
        assertEquals(draft, shapeRecoveryWeek(draft, emptyList(), emptyList(), SafetyConstraints(), config).week)
    }

    @Test
    fun `reaktivna pauza zaustavlja indeks i povratak nema nadoknadu`() {
        val start = TemplateCursor(nextTemplateWeek = 4, lastToleratedTemplateWeek = 3, developmentWeeksCompleted = 3)
        assertTrue(elbowDeloadDue(start, config, totalDevelopmentWeeks = 6))
        assertFalse(elbowDeloadDue(start, config, totalDevelopmentWeeks = 3))
        val paused = advanceTemplate(start, WeekKind.REAKTIVNI_DELOAD, tolerated = true)
        assertTrue(paused.paused)
        assertFalse(elbowDeloadDue(paused, config, totalDevelopmentWeeks = 6))
        assertEquals(paused, advanceTemplate(paused, WeekKind.TRENING, tolerated = true))
        assertEquals(paused, advanceTemplate(paused, WeekKind.PAUZA, tolerated = false))
        val repeated = resumeTemplate(paused, ResumeChoice.REPEAT_TOLERATED)
        assertEquals(3, repeated.nextTemplateWeek)
        assertEquals(4, resumeTemplate(paused, ResumeChoice.MODIFIED_NEXT).nextTemplateWeek)
        assertEquals(4, advanceTemplate(repeated, WeekKind.TRENING, tolerated = true).nextTemplateWeek)
        assertEquals(start, advanceTemplate(start, WeekKind.DELOAD, tolerated = true))
    }

    @Test
    fun `spajanje je tranzitivno i ne spaja razdvojene faze`() {
        val first = phase(id = "a")
        val second = first.copy(id = "b", start = first.end, end = first.end.plusDays(2))
        val third = first.copy(id = "c", start = second.end, end = second.end.plusDays(2))
        val fourth = first.copy(id = "d", start = third.end.plusDays(1), end = third.end.plusDays(2))
        val result = mergeRecoveryPhases(listOf(fourth, third, first, second))
        assertEquals(2, result.size)
        assertEquals(listOf("b", "c"), result.first().mergedIds)
        assertEquals("d", result.last().id)
    }

    @Test
    fun `dve odvojene faze u istoj nedelji ne nestaju iz oblikovanja`() {
        val early = phase(limits = RecoveryLimits(maxSets = 4), id = "early").copy(end = date.plusDays(1))
        val late =
            phase(RecoveryPhaseType.INJURY_DELOAD, limits = RecoveryLimits(maxSets = 1), id = "late")
                .copy(start = date.plusDays(2))
        val draft = week(4, block())
        val secondDay = draft.days.single().copy(date = date.plusDays(3))
        val twoDays = draft.copy(days = draft.days + secondDay)
        val out = shapeRecoveryWeek(twoDays, listOf(early, late), listOf(actual(block())), SafetyConstraints(), config)
        assertEquals(
            1,
            requireNotNull(out.week)
                .days
                .first()
                .blocks
                .single()
                .sets,
        )
        assertEquals(RecoveryPhaseType.INJURY_DELOAD, requireNotNull(out.phase).type)
        assertEquals(listOf("late"), out.phase.mergedIds)
    }

    @Test
    fun `sema i EMOM metapodaci se skracuju uz dozu`() {
        val scheme = item().copy(reps = null, repsScheme = listOf(5, 4, 3, 2, 1))
        val base =
            block(5, scheme, BlockKind.EMOM).copy(
                emomIntervalSec = 45,
                meta =
                    dev.trening.engine.model
                        .metaOf(MetaKeys.ROUND_OFFSETS to JsonArray((1..5).map(::JsonPrimitive))),
            )
        val out = shapeRecoveryWeek(week(4, base), listOf(phase()), listOf(actual(base)), SafetyConstraints(), config)
        val next =
            requireNotNull(out.week)
                .days
                .single()
                .blocks
                .single()
        assertTrue(requireNotNull(next.sets) < 5)
        assertEquals(next.sets, requireNotNull(next.items.single().repsScheme).size)
        assertEquals(next.sets, (next.meta[MetaKeys.ROUND_OFFSETS] as JsonArray).size)
        assertEquals(60, next.emomIntervalSec)
    }

    @Test
    fun `informativan blok opstaje a zabranjen ili nulta doza se izostavlja`() {
        val info = block(kind = BlockKind.TEKST).copy(items = emptyList())
        val penalty = block(kind = BlockKind.PENALTY, position = 1)
        val active = block(sets = 1, position = 2)
        val out =
            shapeRecoveryWeek(
                week(4, info, penalty, active),
                listOf(phase()),
                listOf(actual(block(sets = 1, item = item(reps = 1)))),
                SafetyConstraints(),
                config,
            )
        assertEquals(listOf(info), requireNotNull(out.week).days.single().blocks)
        assertEquals(2, out.modifications.size)
    }

    @Test
    fun `ponavljanja i sekunde iste vezbe imaju odvojene stvarne budzete`() {
        val reps = block(sets = 5)
        val seconds = block(sets = 5, item = item().copy(reps = null, durationSec = 100), position = 1)
        val actual = ExecutedWeek(week(3, reps, seconds), true, true, true)
        val out =
            shapeRecoveryWeek(
                week(4, reps, seconds),
                listOf(phase()),
                listOf(actual),
                SafetyConstraints(),
                config,
            )
        val blocks = requireNotNull(out.week).days.single().blocks
        assertEquals(2, blocks.size)
        assertTrue(requireNotNull(blocks[0].items.single().reps) * requireNotNull(blocks[0].sets) <= 30)
        assertTrue(requireNotNull(blocks[1].items.single().durationSec) * requireNotNull(blocks[1].sets) <= 300)
    }

    @Test
    fun `pauza po ponavljanju i EMOM interval ne postaju gusci od stvarne nedelje`() {
        val actualRest = block().copy(restSec = null, restPerRepSec = 5)
        val draftRest = actualRest.copy(restPerRepSec = 2)
        val actualEmom = block(kind = BlockKind.EMOM, position = 1).copy(restSec = null, emomIntervalSec = 90)
        val draftEmom = actualEmom.copy(emomIntervalSec = 45)
        val history = ExecutedWeek(week(3, actualRest, actualEmom), true, true, true)
        val out =
            shapeRecoveryWeek(
                week(4, draftRest, draftEmom),
                listOf(phase()),
                listOf(history),
                SafetyConstraints(),
                config,
            )
        val blocks = requireNotNull(out.week).days.single().blocks
        assertEquals(5, blocks[0].restPerRepSec)
        assertEquals(90, blocks[1].emomIntervalSec)
    }

    @Property
    @Test
    fun `property deload i spoj nikad ne povecavaju dozu`() =
        runBlocking {
            checkAll(
                PropTestConfig(seed = 40_2026L, iterations = 1_000, shrinkingMode = ShrinkingMode.Off),
                Arb.int(1..10),
                Arb.int(1..100),
                Arb.int(0..BlockKind.entries.lastIndex),
            ) { sets, reps, kindIndex ->
                val source = block(sets, item(reps), BlockKind.entries[kindIndex])
                val planned = week(4, source)
                val out =
                    shapeRecoveryWeek(
                        planned,
                        listOf(
                            phase(),
                            phase(RecoveryPhaseType.INJURY_DELOAD, limits = RecoveryLimits(maxSets = 8), id = "injury"),
                        ),
                        listOf(actual(source)),
                        SafetyConstraints(),
                        this@RecoveryTest.config,
                    )
                val result =
                    requireNotNull(out.week)
                        .days
                        .single()
                        .blocks
                        .singleOrNull()
                if (result != null) {
                    val resultSets = requireNotNull(result.sets)
                    val resultReps = requireNotNull(result.items.single().reps)
                    assertTrue(resultSets <= sets)
                    assertTrue(resultReps <= reps)
                    assertTrue(resultSets * resultReps <= sets * reps)
                    assertTrue(requireNotNull(result.restSec) >= requireNotNull(source.restSec))
                }
                assertNotNull(out.phase)
            }
        }
}
