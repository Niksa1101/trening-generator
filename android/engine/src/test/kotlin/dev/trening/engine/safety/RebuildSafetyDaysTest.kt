package dev.trening.engine.safety

import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.WeekKind
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.week.CyclePlanInput
import dev.trening.engine.week.buildCyclePlan
import kotlinx.serialization.json.decodeFromJsonElement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class RebuildSafetyDaysTest {
    private val config = RuleConfigs.current
    private val on = LocalDate.of(2026, 11, 9)
    private val constraints = SafetyConstraints(elbowPhase = ElbowPhase.L0, dipsPhase = DipsPhase.P2)
    private val source =
        CyclePlanInput(
            cycle =
                EngineJson
                    .decodeFromJsonElement<CycleInput>(
                        Fixtures.jsonObject("parity/cycle-beast-normal-default-golden.json").getValue("input"),
                    ).copy(startPhases = ElbowPhases(ElbowPhase.L0, DipsPhase.P2)),
        )

    @Test
    fun `generated substitution preserves the date and previously reduced dose`() {
        val (templateDay, replacement) = derivedAlternative()
        val stored = earlierRevision(templateDay, replacement)
        val result = rebuildSafetyDays(listOf(stored), source, config, on) { constraints }

        val updated = result.days.single()
        val block = updated.blocks.single()
        assertEquals(stored.copy(blocks = listOf(block)), updated)
        assertEquals(1, block.sets)
        assertEquals(stored.blocks.single().restSec, block.restSec)
        assertEquals(replacement.items.single().copy(targetRir = 4), block.items.single())
        val change = result.modifications.single()
        assertEquals(ReasonCode.INJURY_SUBSTITUTION, change.reason)
        assertEquals(stored.date, change.target.date.toString())
        assertEquals(stored.weekIndex, change.target.weekIndex)
        val storedBlock = stored.blocks.single()
        val storedItem = storedBlock.items.single()
        assertEquals(storedItem.exerciseCode, change.before?.exercise)
        assertEquals(replacement.items.single().exerciseCode, change.after?.exercise)
    }

    @Test
    fun `required dose increase or missing template leaves the stored day for validation`() {
        val (templateDay, replacement) = derivedAlternative()
        val stored = earlierRevision(templateDay, replacement)
        val previousBlock = stored.blocks.single()
        val candidateReps = checkNotNull(replacement.items.single().reps)
        val smaller = previousBlock.copy(items = listOf(previousBlock.items.single().copy(reps = candidateReps - 1)))
        val days =
            listOf(
                stored.copy(blocks = listOf(smaller)),
                stored.copy(date = LocalDate.parse(stored.date).plusDays(1).toString(), templateDay = null),
            )
        val result = rebuildSafetyDays(days, source, config, on) { constraints }
        assertEquals(days, result.days)
        assertTrue(result.modifications.isEmpty())
    }

    private fun derivedAlternative(): Pair<GeneratedDay, GeneratedBlock> {
        val cycle = source.cycle.copy(elbowMode = true)
        val plan = buildCyclePlan(source.copy(cycle = cycle, safety = constraints), config, on)
        for (day in plan.plan.days.filter { it.weekKind == WeekKind.TRENING }) {
            for (block in day.blocks.filter { it.kind == BlockKind.RAVNE && (it.sets ?: 0) > 1 }) {
                val item = block.items.singleOrNull() ?: continue
                val original = item.substitutedFrom ?: continue
                if ((item.reps ?: 0) > 1 && constraints.forbids(original, block.kind) &&
                    !constraints.forbids(item.exerciseCode, block.kind)
                ) {
                    return day to block
                }
            }
        }
        error("Beast fixture requires a usable elbow substitution")
    }

    private fun earlierRevision(
        day: GeneratedDay,
        block: GeneratedBlock,
    ): GeneratedDay {
        val item = block.items.single()
        val stored =
            block.copy(
                sets = 1,
                restSec = (block.restSec ?: 0) + 30,
                items =
                    listOf(
                        item.copy(
                            exerciseCode = checkNotNull(item.substitutedFrom),
                            substitutedFrom = null,
                            reps = checkNotNull(item.reps) + 5,
                            targetRir = 4,
                        ),
                    ),
            )
        return day.copy(
            date = LocalDate.parse(day.date).minusWeeks(1).toString(),
            weekIndex = day.weekIndex + 10,
            blocks = listOf(stored),
        )
    }
}
