package dev.trening.engine.week

import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.model.WeekKind
import dev.trening.engine.rules.RuleConfigs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class BudgetTest {
    private val date = LocalDate.of(2026, 11, 18)
    private val config = RuleConfigs.current

    private fun item(
        code: ExerciseCode = ExerciseCode.ZGIB,
        reps: Int? = 10,
        duration: Int? = null,
        role: ItemRole? = null,
        load: Int? = null,
        variant: String? = null,
    ) = GeneratedItem(
        position = 0,
        exerciseCode = code,
        reps = reps,
        durationSec = duration,
        perLeg = false,
        role = role,
        loadG = load,
        variantCode = variant,
        targetRir = 2,
    )

    private fun block(
        kind: BlockKind = BlockKind.RAVNE,
        sets: Int = 2,
        vararg items: GeneratedItem,
    ) = GeneratedBlock(
        position = 0,
        kind = kind,
        sets = sets,
        restKind = RestKind.FIKSNA,
        restSec = 60,
        items = items.toList(),
    )

    private fun week(
        index: Int = 3,
        vararg blocks: GeneratedBlock,
    ) = WeekDraft(
        weekIndex = index,
        weekKind = WeekKind.TRENING,
        days = listOf(DraftDay(date, index, WeekKind.TRENING, DayType.UPPER, blocks = blocks.toList())),
    )

    @Test
    fun `daily and weekly counts distinguish multipart sets from EMOM rounds`() {
        val scheme = item(reps = null).copy(repsScheme = listOf(4, 3, 2))
        for ((kind, sets, reps) in listOf(
            Triple(BlockKind.TH_BH, 4, 36),
            Triple(BlockKind.TH_BH, 3, 27),
            Triple(BlockKind.EMOM, 3, 9),
        )) {
            val report = countBudget(week(3, block(kind, sets, scheme)))
            for (summary in listOf(report.daily.getValue(date), report.weekly)) {
                val count = summary.byExercise.getValue(scheme.exerciseCode)
                assertEquals(sets, count.sets, "$kind")
                assertEquals(reps, count.reps, "$kind")
            }
        }
    }

    @Test
    fun `limiter charges executable multipart dose against the elbow cap`() {
        val scheme = item(reps = null).copy(repsScheme = listOf(4, 3, 2))
        val prior = week(2, block(BlockKind.RAVNE, 3, item(reps = 10)))
        val planned =
            week(3, block(BlockKind.TH_BH, 4, scheme), block(BlockKind.RAVNE, 1, item(reps = 10)).copy(position = 1))
        val out = limitBudget(planned, BudgetLimits(prior, elbowMode = true, previousTolerated = true), config)
        val blocks =
            out.draft.days
                .single()
                .blocks
        val actual =
            blocks.sumOf { block ->
                block.items.sumOf { item ->
                    (item.repsScheme?.sum() ?: requireNotNull(item.reps)) * requireNotNull(block.sets)
                }
            }
        val cap = (30 * (1 + config.elbow.weeklyGrowthCapFraction)).toInt()
        assertTrue(actual in 27..cap, "actual $actual / $cap")
        assertEquals(
            actual,
            out.report.weekly.byExercise
                .getValue(scheme.exerciseCode)
                .reps,
        )
        assertEquals(
            listOf(4, 3, 2),
            blocks
                .first()
                .items
                .single()
                .repsScheme,
        )
        assertTrue(out.modifications.any { it.reason == ReasonCode.WEEKLY_GROWTH_CAP })
    }

    @Test
    fun `return after interruption treats previous load as a ceiling`() {
        val prior = week(2, block(BlockKind.RAVNE, 1, item(load = 20_000)))
        for (tolerated in listOf(true, false)) {
            for ((proposed, expected) in listOf(null to null, 5_000 to 5_000, 25_000 to 20_000)) {
                val planned = week(3, block(BlockKind.RAVNE, 1, item(reps = 5, load = proposed)))
                val out =
                    limitBudget(
                        planned,
                        BudgetLimits(prior, previousTolerated = tolerated, missedWeek = tolerated),
                        config,
                    )
                val load =
                    out.draft.days
                        .single()
                        .blocks
                        .single()
                        .items
                        .single()
                        .loadG
                assertEquals(expected, load, "tolerated=$tolerated, proposed=$proposed")
            }
        }
    }

    @Test
    fun `weekly reps win over concurrent load growth across all occurrences`() {
        val priorDay = week(2, block(BlockKind.RAVNE, 1, item(reps = 10, load = 20_000))).days.single()
        val prior = week(2).copy(days = listOf(priorDay, priorDay.copy(date = date.plusDays(1))))
        for ((first, second, load) in listOf(
            Triple(11, 11, 25_000),
            Triple(10, 11, 25_000),
            Triple(11, 10, 25_000),
            Triple(10, 10, 25_000),
            Triple(11, 11, 20_000),
        )) {
            val a = week(3, block(BlockKind.RAVNE, 1, item(reps = first, load = load))).days.single()
            val b =
                a.copy(
                    date = date.plusDays(1),
                    blocks = listOf(block(BlockKind.RAVNE, 1, item(reps = second, load = load))),
                )
            val out =
                limitBudget(week(3).copy(days = listOf(a, b)), BudgetLimits(prior, previousTolerated = true), config)
            val doses =
                out.draft.days
                    .flatMap { it.blocks }
                    .map { it.items.single() }
            assertEquals(listOf(first, second), doses.map { it.reps })
            val expected = if (first + second > 20) 20_000 else load
            assertEquals(listOf(expected, expected), doses.map { it.loadG })
        }
    }

    @Test
    fun `new exercise obeys remaining weekly and daily family budgets`() {
        val priorDay = week(2, block(BlockKind.RAVNE, 1, item(reps = 20))).days.single()
        val new = ExerciseCode.NEUTRALNI_ZGIB
        for ((priorDays, used, expected) in listOf(Triple(1, 23, 0), Triple(1, 21, 2), Triple(2, 23, 0))) {
            val prior = week(2).copy(days = List(priorDays) { priorDay.copy(date = date.plusDays(it.toLong())) })
            val established = week(3, block(BlockKind.RAVNE, 1, item(reps = used))).days.single()
            val newcomer = block(BlockKind.RAVNE, 1, item(new, 5)).copy(position = 1)
            val days =
                if (priorDays == 1) {
                    // The extra day has no matching daily cap, isolating the weekly ceiling.
                    listOf(established, established.copy(date = date.plusDays(1), blocks = listOf(newcomer)))
                } else {
                    listOf(established.copy(blocks = established.blocks + newcomer))
                }
            val proposal = week(3).copy(days = days)
            val out = limitBudget(proposal, BudgetLimits(prior, previousTolerated = true), config)
            val added =
                out.draft.days.flatMap { it.blocks }.flatMap { it.items }.filter { it.exerciseCode == new }.sumOf {
                    it.reps
                        ?: 0
                }
            assertEquals(expected, added, "priorDays=$priorDays, used=$used")
        }
    }

    @Test
    fun `EMOM uses comparable interval and records restored density`() {
        val emom = block(BlockKind.EMOM, 1, item()).copy(restKind = RestKind.EMOM, restSec = null, emomIntervalSec = 90)
        val prior = week(2, block(BlockKind.RAVNE, 1, item()).copy(restSec = 120), emom.copy(position = 1))
        for ((interval, reps, missed) in listOf(Triple(60, 10, true), Triple(120, 10, true), Triple(60, 12, false))) {
            val planned = week(3, emom.copy(emomIntervalSec = interval, items = listOf(item(reps = reps))))
            val out = limitBudget(planned, BudgetLimits(prior, previousTolerated = true, missedWeek = missed), config)
            val result =
                out.draft.days
                    .single()
                    .blocks
                    .single()
            assertEquals(maxOf(interval, 90), result.emomIntervalSec)
            assertEquals(reps, result.items.single().reps)
            assertEquals(null, result.restSec)
            val change = out.modifications.singleOrNull { it.action == AdjustmentAction.EXTEND_REST }
            if (interval < 90) {
                assertEquals(interval, change?.before?.restSec)
                assertEquals(90, change?.after?.restSec)
                assertEquals(ReasonCode.PROGRESSION_ONE_DIMENSION, change?.reason)
            } else {
                assertEquals(null, change)
            }
        }
    }

    @Test
    fun `broji svaki blok i svaku stavku ukljucujuci skrivene stimuluse`() {
        val cases =
            listOf(
                BlockKind.ACTIVE_REST,
                BlockKind.KOMPLEKS,
                BlockKind.HIIT,
                BlockKind.SUPERSET,
                BlockKind.PENALTY,
            )
        val blocks =
            cases.mapIndexed { n, kind ->
                block(
                    kind,
                    2,
                    item(ExerciseCode.ZGIB).copy(position = n, substitutedFrom = ExerciseCode.CHIN_UP),
                    item(ExerciseCode.SKLEK).copy(position = n + 10),
                ).copy(position = n)
            } +
                block(
                    BlockKind.RAVNE,
                    2,
                    item(ExerciseCode.ODRUCENJE_BUCICAMA, reps = 12, role = ItemRole.ACCESSORY, load = 3000),
                ) +
                block(BlockKind.RAVNE, 1, item(ExerciseCode.INCLINE_SKLEK, reps = 8, role = ItemRole.REHAB))
        val out = countBudget(week(3, *blocks.toTypedArray()), mapOf(date to SessionEffort(7, 40)))
        assertEquals(
            100,
            out.weekly.byExercise
                .getValue(ExerciseCode.ZGIB)
                .reps,
        )
        assertFalse(out.weekly.byExercise.containsKey(ExerciseCode.CHIN_UP))
        assertEquals(
            100,
            out.weekly.byExercise
                .getValue(ExerciseCode.SKLEK)
                .reps,
        )
        assertEquals(
            24,
            out.weekly.byExercise
                .getValue(ExerciseCode.ODRUCENJE_BUCICAMA)
                .reps,
        )
        assertEquals(
            8,
            out.weekly.byExercise
                .getValue(ExerciseCode.INCLINE_SKLEK)
                .reps,
        )
        assertEquals(
            100,
            out.daily
                .getValue(date)
                .byFamily
                .getValue(Pattern.VUCA)
                .reps,
        )
        assertEquals(280, out.weekly.sessionRpeMinutes)
        assertTrue(out.weekly.byMuscle.isNotEmpty())
        assertTrue(
            out.weekly.byMuscle.values
                .any { it.directHardSets > 0 },
        )
    }

    @Test
    fun `izometrija teg i varijanta se ne pretvaraju u ponavljanja`() {
        val hold = item(ExerciseCode.ZADRZAJ_GORE_PROPADANJE, reps = null, duration = 30)
        val weighted = item(ExerciseCode.ODRUCENJE_BUCICAMA, reps = 12, load = 4000, variant = "bucica_4kg")
        val out = countBudget(week(3, block(BlockKind.TH_BH, 2, hold), block(BlockKind.RAVNE, 2, weighted)))
        assertEquals(
            0,
            out.weekly.byExercise
                .getValue(hold.exerciseCode)
                .reps,
        )
        assertEquals(
            60,
            out.weekly.byExercise
                .getValue(hold.exerciseCode)
                .isometricSec,
        )
        assertEquals(
            4000,
            out.weekly.byExercise
                .getValue(weighted.exerciseCode)
                .maxLoadG,
        )
        assertEquals(
            setOf("bucica_4kg"),
            out.weekly.byExercise
                .getValue(weighted.exerciseCode)
                .variants,
        )
        assertEquals(
            24,
            out.weekly.byExercise
                .getValue(weighted.exerciseCode)
                .reps,
        )
    }

    @Test
    fun `tekstualni rehab bez doze se ne ubraja`() {
        val empty = item(ExerciseCode.INCLINE_SKLEK, reps = null, role = ItemRole.REHAB)
        val report = countBudget(week(3, block(BlockKind.TEKST, 1, empty)))
        assertTrue(report.weekly.byExercise.isEmpty())
        assertTrue(report.weekly.byMuscle.isEmpty())
    }

    @Test
    fun `lakat rast najvise petnaest posto po vezbi`() {
        val previous = week(2, block(BlockKind.RAVNE, 10, item(reps = 10)))
        val planned = week(3, block(BlockKind.RAVNE, 10, item(reps = 15)))
        val out = limitBudget(planned, BudgetLimits(previous, elbowMode = true, previousTolerated = true), config)
        val reps =
            out.report.weekly.byExercise
                .getValue(ExerciseCode.ZGIB)
                .reps
        assertTrue(reps <= 115)
        assertTrue(reps >= 100)
        assertTrue(out.modifications.any { it.reason == ReasonCode.WEEKLY_GROWTH_CAP })
    }

    @Test
    fun `nema nadoknade posle propustene nedelje i porodica ne raste preko tolerisanog`() {
        val previous = week(2, block(BlockKind.RAVNE, 2, item(ExerciseCode.ZGIB, reps = 10)))
        val planned = week(3, block(BlockKind.RAVNE, 3, item(ExerciseCode.ZGIB, reps = 20)))
        val out =
            limitBudget(
                planned,
                BudgetLimits(previous, elbowMode = true, previousTolerated = true, missedWeek = true),
                config,
            )
        assertTrue(
            out.report.weekly.byExercise
                .getValue(ExerciseCode.ZGIB)
                .reps <= 20,
        )
        assertTrue(
            out.report.weekly.byFamily
                .getValue(Pattern.VUCA)
                .reps <= 20,
        )
    }

    @Test
    fun `bez validne baze pocinje konzervativno bez deljenja nulom`() {
        val planned = week(3, block(BlockKind.RAVNE, 2, item(reps = 20, load = 5000)))
        val out = limitBudget(planned, BudgetLimits(), config)
        assertTrue(
            out.report.weekly.byExercise
                .getValue(ExerciseCode.ZGIB)
                .reps <= 5,
        )
        assertEquals(
            null,
            out.draft.days
                .single()
                .blocks
                .single()
                .items
                .single()
                .loadG,
        )
    }

    @Test
    fun `jedna glavna dimenzija raste u koraku`() {
        val previous = week(2, block(BlockKind.RAVNE, 2, item(reps = 10, load = 2000, variant = "v1")))
        val planned =
            week(3, block(BlockKind.RAVNE, 3, item(reps = 12, load = 4000, variant = "v2")).copy(restSec = 30))
        val out = limitBudget(planned, BudgetLimits(previous, previousTolerated = true), config)
        val nextBlock =
            out.draft.days
                .single()
                .blocks
                .single()
        val next = nextBlock.items.single()
        assertEquals(2, nextBlock.sets)
        assertEquals(60, nextBlock.restSec)
        assertEquals(2000, next.loadG)
        assertEquals("v1", next.variantCode)
        assertTrue(out.modifications.any { it.reason == ReasonCode.PROGRESSION_ONE_DIMENSION })
    }

    @Test
    fun `dnevni plafon porodice koristi odgovarajuci prethodni dan`() {
        val priorDay = week(2, block(BlockKind.RAVNE, 2, item(reps = 10)))
        val previous =
            priorDay.copy(
                days = listOf(priorDay.days.single(), priorDay.days.single().copy(date = date.plusDays(1))),
            )
        val proposedDay = week(3, block(BlockKind.RAVNE, 2, item(reps = 20)))
        val planned =
            proposedDay.copy(
                days = listOf(proposedDay.days.single(), proposedDay.days.single().copy(date = date.plusDays(1))),
            )
        val out = limitBudget(planned, BudgetLimits(previous, elbowMode = true, previousTolerated = true), config)
        assertTrue(
            out.report.daily
                .getValue(date)
                .byFamily
                .getValue(Pattern.VUCA)
                .reps <= 23,
        )
        assertTrue(
            out.report.daily
                .getValue(date.plusDays(1))
                .byFamily
                .getValue(Pattern.VUCA)
                .reps <= 23,
        )
    }

    @Test
    fun `gustina se ne povecava ispod tolerisane pauze`() {
        val previous = week(2, block(BlockKind.RAVNE, 2, item(reps = 10)).copy(restSec = 90))
        val planned = week(3, block(BlockKind.RAVNE, 2, item(reps = 10)).copy(restSec = 30))
        val out = limitBudget(planned, BudgetLimits(previous, previousTolerated = true), config)
        assertEquals(
            90,
            out.draft.days
                .single()
                .blocks
                .single()
                .restSec,
        )
        assertTrue(out.modifications.any { it.reason == ReasonCode.PROGRESSION_ONE_DIMENSION })
    }

    @Test
    fun `ista ulazna nedelja daje isti redosled izmena`() {
        val prior = week(2, block(BlockKind.RAVNE, 2, item(reps = 5)))
        val planned = week(3, block(BlockKind.RAVNE, 3, item(reps = 20)))
        val a = limitBudget(planned, BudgetLimits(prior, elbowMode = true, previousTolerated = true), config)
        val b = limitBudget(planned, BudgetLimits(prior, elbowMode = true, previousTolerated = true), config)
        assertEquals(a, b)
        assertFalse(a.modifications.isEmpty())
    }
}
