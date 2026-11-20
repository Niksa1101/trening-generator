package dev.trening.engine.specialization

import dev.trening.engine.Engine
import dev.trening.engine.catalog.Tissue
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.injury.Restriction
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.AccessoryState
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.SetFormula
import dev.trening.engine.model.SpecPriority
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.metaOf
import dev.trening.engine.model.setFormulas
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.week.countBudget
import kotlinx.serialization.json.encodeToJsonElement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class InclineRebalanceTest {
    private val config = RuleConfigs.current
    private val monday = LocalDate.of(2026, 11, 16)
    private val thursday = monday.plusDays(3)
    private val saturday = monday.plusDays(5)
    private val input =
        SpecializationInput(
            goal = Goal.IZGLED,
            targets = listOf(SpecializationTarget(MuscleGroup.CHEST_UPPER, SpecPriority.HIGH)),
            equipment = listOf(EquipmentKind.SUPPORT),
        )

    @Test
    fun `AT15 existing Letnji decline is retained without another exposure`() {
        val existing = block(1, 3, item(ExerciseCode.DECLINE_SKLEK), kind = BlockKind.PIRAMIDA_SILAZNA)
        val draft = week(day(thursday, incline(sets = 6), existing))
        val result = Engine.applySpecialization(draft, input, config)
        assertEquals(listOf(existing), declineBlocks(result))
        assertTrue(result.modifications.any { it.reason == ReasonCode.INCLINE_REDUCED })
        assertFalse(result.modifications.any { it.reason == ReasonCode.SPEC_DECLINE_ADDED })
    }

    @Test
    fun `AT16 P0 substitution and explicitly protected work remain unchanged`() {
        val rehab =
            incline(position = 1).copy(
                items = listOf(item(ExerciseCode.USKI_INCLINE_SKLEK).copy(rehabSubstitution = true)),
            )
        val main = block(2, 2, item(ExerciseCode.INCLINE_SKLEK, role = ItemRole.MAIN))
        val maintenance = block(3, 2, item(ExerciseCode.INCLINE_SKLEK, role = ItemRole.MAINTENANCE))
        val test = block(4, 2, item(ExerciseCode.INCLINE_SKLEK, role = ItemRole.TEST), kind = BlockKind.TEST)
        val standard = block(5, 2, item(ExerciseCode.SKLEK))
        val draft =
            week(
                day(
                    thursday,
                    incline(sets = 6),
                    rehab,
                    main,
                    maintenance,
                    test,
                    standard,
                ).copy(dipsPhase = DipsPhase.P0),
            )
        val result = applySpecialization(draft, input.copy(elbowMode = true), config)
        assertEquals(
            listOf(rehab, main, maintenance, test, standard),
            result.draft.days
                .single()
                .blocks
                .drop(1),
        )
        assertTrue(result.modifications.any { it.reason == ReasonCode.ACCESSORY_OMITTED })
    }

    @Test
    fun `AT18 no support or no reclaimed sets produces an omission with no load`() {
        val ample = week(day(thursday, incline(sets = 6)))
        val noSupport = applySpecialization(ample, input.copy(equipment = emptyList()), config)
        assertTrue(declineBlocks(noSupport).isEmpty())
        assertEquals(ReasonCode.SPEC_NO_EQUIPMENT, noSupport.modifications.last().reason)
        assertNull(noSupport.modifications.last().after)

        val small = week(day(thursday, incline(sets = 1, reps = 12)))
        val noBudget = applySpecialization(small, input, config)
        assertTrue(declineBlocks(noBudget).isEmpty())
        assertEquals(ReasonCode.SPEC_NO_BUDGET, noBudget.modifications.last().reason)
        assertEquals(
            6,
            noBudget.draft.days
                .single()
                .blocks
                .single()
                .items
                .single()
                .reps,
        )
    }

    @Test
    fun `eligible dose goes to Thursday as a separate block without a max formula`() {
        val draft = week(day(monday, incline(sets = 6)), day(thursday, block(0, 3, item(ExerciseCode.SKLEK))))
        val result = applySpecialization(draft, input, config)
        val added = declineBlocks(result).single()
        assertEquals(
            added,
            result.draft.days
                .last()
                .blocks
                .last(),
        )
        assertEquals(1, added.sets)
        assertEquals(RestKind.FIKSNA, added.restKind)
        assertEquals(150, added.restSec)
        assertEquals(8, added.items.single().reps)
        assertEquals(4, added.items.single().targetRir)
        assertNull(added.items.single().baseCode)
        assertNull(added.items.single().pct)
        assertEquals(listOf(1, 2), result.modifications.map { it.seq })
    }

    @Test
    fun `second exposure uses explicitly recovered Saturday or falls back to Monday`() {
        val rules = config.specialization
        val two = config.copy(specialization = rules.copy(decline = rules.decline.copy(exposuresPerWeek = 2)))
        val draft = week(day(monday, incline(sets = 12)), day(thursday), day(saturday))

        fun dates(input: SpecializationInput) =
            applySpecialization(draft, input, two)
                .modifications
                .filter { it.reason == ReasonCode.SPEC_DECLINE_ADDED }
                .map { it.target.date }
        assertEquals(listOf(thursday, monday), dates(input))
        assertEquals(listOf(thursday, saturday), dates(input.copy(extraRecoveryDays = listOf(saturday))))
    }

    @Test
    fun `elbow mode needs measured decline tolerance and calibrated support`() {
        val draft = week(day(thursday, incline(sets = 10)).copy(dipsPhase = DipsPhase.P0))
        val previous =
            AccessoryProgress(ExerciseCode.DECLINE_SKLEK, AccessoryState.HOLDING, supportHeightCm = 25, reps = 12)
        val safety = SafetyConstraints(tolerated = listOf(ToleratedVolume(ExerciseCode.DECLINE_SKLEK, 9, 9)))
        val allowed = input.copy(elbowMode = true, safety = safety, accessories = listOf(previous))
        val out = applySpecialization(draft, allowed, config)
        assertEquals(
            9,
            declineBlocks(out)
                .single()
                .items
                .single()
                .reps,
        )
        assertEquals(
            25,
            declineBlocks(out)
                .single()
                .items
                .single()
                .supportHeightCm,
        )

        val failed =
            listOf(
                allowed.copy(accessories = emptyList()),
                allowed.copy(safety = null),
                allowed.copy(safety = safety.copy(hardStop = true)),
                allowed.copy(accessories = listOf(previous.copy(state = AccessoryState.PAUSED))),
                allowed.copy(
                    safety =
                        safety.copy(
                            restrictions =
                                listOf(
                                    Restriction(RestrictionKind.FORBID_EXERCISE, exercise = previous.exercise),
                                ),
                        ),
                ),
            )
        failed.forEach { unsafe ->
            val result = applySpecialization(draft, unsafe, config)
            assertTrue(declineBlocks(result).isEmpty())
            assertEquals(ReasonCode.ACCESSORY_OMITTED, result.modifications.last().reason)
        }
    }

    @Test
    fun `shortening a complex preserves the other member's work and rest windows`() {
        val removedFormula = SetFormula(TestCode.S, 20, 0.6, 0.6)
        val keptFormula = SetFormula(TestCode.Z, 24, 0.5, 0.5)
        val complex =
            block(0, 2, item(ExerciseCode.INCLINE_SKLEK), item(ExerciseCode.ZGIB), kind = BlockKind.KOMPLEKS)
                .copy(
                    restKind = RestKind.ACTIVE_REST,
                    restSec = 120,
                    meta =
                        metaOf(
                            MetaKeys.SET_FORMULAS to
                                EngineJson.encodeToJsonElement(
                                    mapOf(
                                        "0" to listOf(removedFormula),
                                        "1" to listOf(keptFormula),
                                    ),
                                ),
                        ),
                )
        val emom = block(2, 3, item(ExerciseCode.INCLINE_SKLEK), kind = BlockKind.EMOM).copy(emomIntervalSec = 60)
        val draft = week(day(thursday, complex, incline(position = 1, sets = 6), emom))
        val result = applySpecialization(draft, input, config)
        val shaped =
            result.draft.days
                .single()
                .blocks
                .first()
        assertEquals(BlockKind.RAVNE, shaped.kind)
        assertEquals(complex.sets, shaped.sets)
        assertEquals(complex.restKind, shaped.restKind)
        assertEquals(complex.restSec, shaped.restSec)
        assertEquals(complex.items.last().copy(position = 0), shaped.items.single())
        assertEquals(mapOf("0" to listOf(keptFormula)), shaped.meta.setFormulas)
        assertEquals(
            emom,
            result.draft.days
                .single()
                .blocks
                .first { it.position == 2 },
        )
    }

    @Test
    fun `non-training weeks and maintenance only targets have no overlay`() {
        val draft = week(day(thursday, incline(sets = 4)))
        val recovery = draft.copy(weekKind = WeekKind.TAPER)
        val maintaining =
            input.copy(
                targets = listOf(SpecializationTarget(MuscleGroup.CHEST_UPPER, SpecPriority.MAINTAIN)),
            )
        assertSame(draft, applySpecialization(draft, maintaining, config).draft)
        assertSame(recovery, applySpecialization(recovery, input, config).draft)
        val performance =
            draft.copy(
                days =
                    listOf(
                        day(thursday, block(0, 4, item(ExerciseCode.INCLINE_SKLEK, role = null)))
                            .copy(role = TrainingDayRole.PERFORMANCE),
                    ),
            )
        assertSame(performance, applySpecialization(performance, input.copy(goal = Goal.MAX), config).draft)
    }

    @Test
    fun `weekly pressing and relative elbow demand never increase over a range of doses`() {
        for (sets in 1..10) {
            for (reps in 1..24) {
                val draft =
                    week(day(thursday, incline(sets = sets, reps = reps), block(1, 3, item(ExerciseCode.SKLEK))))
                val result = applySpecialization(draft, input, config)
                val original = countBudget(draft).weekly
                val after = countBudget(result.draft).weekly
                val beforePush = original.byFamily.getValue(Pattern.POTISAK)
                val afterPush = after.byFamily.getValue(Pattern.POTISAK)
                assertTrue(afterPush.reps <= beforePush.reps)
                assertTrue(afterPush.sets <= beforePush.sets)
                assertTrue(afterPush.intenseSets <= beforePush.intenseSets)

                fun elbow(week: WeekDraft) =
                    countBudget(week).weekly.byExercise.entries.sumOf { (exercise, dose) ->
                        val level =
                            getExercise(
                                exercise,
                            ).tissues.firstOrNull { it.tissue == Tissue.ELBOW_POSTERIOR }?.level
                        dose.reps * ((level?.ordinal ?: -1) + 1)
                    }
                assertTrue(elbow(result.draft) <= elbow(draft))
                assertEquals(result, applySpecialization(draft, input, config))
            }
        }
    }

    private fun declineBlocks(result: SpecializationOutcome) =
        result.draft.days.flatMap { day ->
            day.blocks.filter { block -> block.items.any { it.exerciseCode == ExerciseCode.DECLINE_SKLEK } }
        }

    private fun item(
        code: ExerciseCode,
        reps: Int = 12,
        role: ItemRole? = ItemRole.ACCESSORY,
    ) = GeneratedItem(0, code, reps = reps, perLeg = false, role = role)

    private fun incline(
        position: Int = 0,
        sets: Int = 2,
        reps: Int = 12,
    ) = block(position, sets, item(ExerciseCode.INCLINE_SKLEK, reps))

    private fun block(
        position: Int,
        sets: Int,
        vararg items: GeneratedItem,
        kind: BlockKind = BlockKind.RAVNE,
    ) = GeneratedBlock(
        position = position,
        sets = sets,
        kind = kind,
        restKind = RestKind.FIKSNA,
        restSec = 90,
        items = items.mapIndexed { index, item -> item.copy(position = index) },
    )

    private fun day(
        date: LocalDate,
        vararg blocks: GeneratedBlock,
    ) = DraftDay(date, 2, WeekKind.TRENING, DayType.UPPER, blocks = blocks.toList())

    private fun week(vararg days: DraftDay) = WeekDraft(2, WeekKind.TRENING, days = days.toList())
}
