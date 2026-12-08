package dev.trening.engine.readiness

import dev.trening.engine.elbow.ProjectionWeek
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.WeekKind
import dev.trening.engine.rules.RuleConfigs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class ReduceByUserTest {
    private companion object {
        const val MAX_STEPS = 30
    }

    private val on = LocalDate.of(2026, 11, 20)
    private val config = RuleConfigs.V1

    @Test
    fun `dodatno smanjenje skracuje serije sa razlogom korisnika i bez rasta doze`() {
        val day = day(block(sets = 5), block(sets = 4, position = 1))
        val reduction = reduceDayByUser(day, config)
        val adjusted = reduction.adjustedDay
        assertEquals(listOf(4, 3), adjusted.blocks.map { it.sets })
        assertTrue(adjusted.blocks.zip(day.blocks).all { (after, before) -> (after.sets ?: 0) <= (before.sets ?: 0) })
        assertTrue(reduction.modifications.isNotEmpty())
        assertTrue(reduction.modifications.all { it.reason == ReasonCode.USER_REDUCE })
        assertTrue(reduction.modifications.all { it.changeSource == ChangeSource.USER })
        // Odmor i ponavljanja po seriji ostaju kakvi jesu.
        assertEquals(day.blocks.map { it.restSec }, adjusted.blocks.map { it.restSec })
        assertEquals(day.blocks.map { it.items.single().reps }, adjusted.blocks.map { it.items.single().reps })
    }

    @Test
    fun `ponovljeno smanjenje nikad ne raste i staje kad nema sta da se smanji`() {
        var current = day(block(sets = 3))
        var steps = 0
        while (steps < MAX_STEPS) {
            val next = reduceDayByUser(current, config)
            assertTrue(volume(next.adjustedDay) <= volume(current))
            if (next.adjustedDay == current) {
                assertTrue(next.modifications.isEmpty())
                break
            }
            current = next.adjustedDay
            steps++
        }
        assertTrue(steps < MAX_STEPS, "smanjenje mora da stane")
        assertEquals(emptyList<GeneratedBlock>(), current.blocks)
    }

    @Test
    fun `dan bez rada koji se moze smanjiti ostaje isti`() {
        val rest = day()
        val reduction = reduceDayByUser(rest, config)
        assertEquals(rest, reduction.adjustedDay)
        assertTrue(reduction.modifications.isEmpty())
    }

    @Test
    fun `smanjenje na L0 danu ne primenjuje ponovo fazne faktore`() {
        val plan =
            day(
                block(sets = 4).copy(restSec = 180),
                block(sets = 4, position = 1, exercise = ExerciseCode.CUCANJ).copy(restSec = 60),
            ).copy(elbowPhase = ElbowPhase.L0, dipsPhase = DipsPhase.P0)
        val reduction = reduceDayByUser(plan, config)
        assertEquals(listOf(3, 3), reduction.adjustedDay.blocks.map { it.sets })
        assertEquals(listOf(180, 60), reduction.adjustedDay.blocks.map { it.restSec })
        assertTrue(reduction.modifications.isNotEmpty())
        assertTrue(reduction.modifications.all { it.reason == ReasonCode.USER_REDUCE })
    }

    @Test
    fun `smanjenje koristi nedelju u fazi iz prosledjene istorije`() {
        val item =
            GeneratedItem(
                position = 0,
                exerciseCode = ExerciseCode.ZGIB,
                reps = 14,
                perLeg = false,
                baseCode = TestCode.Z,
                baseValue = 20,
                pct = 0.7,
            )
        val plan =
            day(block(sets = 5).copy(items = listOf(item)))
                .copy(elbowPhase = ElbowPhase.L2, dipsPhase = DipsPhase.P0)
        val start = on.minusWeeks(1).toString()
        val timeline =
            PhaseTimeline(
                listOf(PhaseHistoryEntry.Elbow(ElbowPhase.L2, start)),
                listOf(ProjectionWeek(start, WeekKind.TRENING), ProjectionWeek(on.toString(), WeekKind.TRENING)),
            )

        val secondWeek = reduceDayByUser(plan, config, timeline)
        assertEquals(
            listOf(item),
            secondWeek.adjustedDay.blocks
                .single()
                .items,
        )
        assertTrue(secondWeek.modifications.all { it.reason == ReasonCode.USER_REDUCE })

        val unknownWeek = reduceDayByUser(plan, config)
        assertEquals(
            0.65,
            unknownWeek.adjustedDay.blocks
                .single()
                .items
                .single()
                .pct,
        )
    }

    private fun volume(day: DraftDay): Int =
        day.blocks.sumOf { (it.sets ?: 1) * it.items.sumOf { item -> item.reps ?: 0 } }

    private fun day(vararg blocks: GeneratedBlock): DraftDay =
        DraftDay(on, weekIndex = 2, weekKind = WeekKind.TRENING, dayType = DayType.UPPER, blocks = blocks.toList())

    private fun block(
        sets: Int,
        position: Int = 0,
        exercise: ExerciseCode = ExerciseCode.ZGIB,
    ): GeneratedBlock =
        GeneratedBlock(
            position,
            BlockKind.RAVNE,
            sets = sets,
            restKind = RestKind.FIKSNA,
            restSec = 90,
            items = listOf(GeneratedItem(position = 0, exerciseCode = exercise, reps = 8, perLeg = false)),
        )
}
