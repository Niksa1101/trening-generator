package dev.trening.engine.periodization

import dev.trening.engine.Engine
import dev.trening.engine.V2Samples
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.WeekKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RecommendNextCycleTest {
    private val config = V2Samples.config
    private val on = V2Samples.on
    private val base = V2Samples.nextCycleInput

    private fun recommend(input: NextCycleInput) = recommendNextCycle(input, config, on)

    @Test
    fun `AT03 tri uzastopna Max ciklusa su dozvoljena uz napredak`() {
        val input =
            base.copy(
                priorities = mapOf(Goal.MAX to 80, Goal.IZGLED to 10, Goal.IZDRZLJIVOST to 10),
                realizedDevelopmentWeeks = mapOf(Goal.MAX to 12),
                prospectiveDevelopmentWeeks = 6,
                lastGoal = Goal.MAX,
                evidence = mapOf(Goal.MAX to GoalEvidence(improving = true, measurementReliable = true)),
            )
        val result = Engine.recommendNextCycle(input, config, on)
        assertEquals(Goal.MAX, result.recommended?.goal)
        assertEquals(ReasonCode.NEXT_CYCLE_RECOMMENDATION, result.reasons.single())
        assertEquals(3, result.candidates.size)
        assertFalse(result.bridge)
    }

    @Test
    fun `deficit broji samo zavrsene razvojne nedelje`() {
        val weeks =
            listOf(
                CompletedCycleWeek(Goal.MAX, WeekKind.TRENING),
                CompletedCycleWeek(Goal.MAX, WeekKind.TRENING),
                CompletedCycleWeek(Goal.MAX, WeekKind.TRENING, completed = false),
                CompletedCycleWeek(Goal.MAX, WeekKind.DELOAD),
                CompletedCycleWeek(Goal.IZGLED, WeekKind.TRENING),
                CompletedCycleWeek(Goal.IZDRZLJIVOST, WeekKind.RETEST),
            )
        val result =
            recommend(
                base.copy(
                    priorities = mapOf(Goal.MAX to 50, Goal.IZGLED to 30, Goal.IZDRZLJIVOST to 20),
                    completedWeeks = weeks,
                    prospectiveDevelopmentWeeks = 7,
                ),
            )
        val max = result.candidates.first { it.goal == Goal.MAX }
        assertEquals(3.0, max.deficit)
        assertEquals(2.0, result.candidates.first { it.goal == Goal.IZGLED }.deficit)
        assertEquals(2.0, result.candidates.first { it.goal == Goal.IZDRZLJIVOST }.deficit)
    }

    @Test
    fun `jednak rezultat razresava prioritet pa stabilan kod`() {
        val input =
            base.copy(
                priorities = mapOf(Goal.MAX to 50, Goal.IZDRZLJIVOST to 50, Goal.IZGLED to 0),
                realizedDevelopmentWeeks = emptyMap(),
                prospectiveDevelopmentWeeks = 6,
            )
        val result = recommend(input)
        assertEquals(Goal.MAX, result.recommended?.goal)
        assertEquals(Goal.IZDRZLJIVOST, result.alternatives.first().goal)
        assertEquals(result, recommend(input))
        assertEquals(result.stamp, recommend(input).stamp)
    }

    @Test
    fun `bez bezbednog stimulansa predlaze bridge`() {
        val result = recommend(base.copy(equipment = emptyList()))
        assertTrue(result.bridge)
        assertNull(result.recommended)
        assertEquals(2, result.bridgeWeeks)
        assertEquals(ReasonCode.BRIDGE_ENTRY, result.reasons.single())
        assertTrue(result.candidates.all { ReasonCode.EQUIPMENT_MISSING in it.blockedBy })
    }

    @Test
    fun `lakat faza i referentna doza uslovljavaju kandidata`() {
        val elbow = base.copy(elbowMode = true, elbowPhase = ElbowPhase.L0, dipsPhase = DipsPhase.P0)
        assertTrue(recommend(elbow).bridge)
        val later =
            elbow.copy(
                elbowPhase = ElbowPhase.L4,
                dipsPhase = DipsPhase.P4,
                tolerated =
                    listOf(
                        ToleratedVolume(ExerciseCode.ZGIB, 5, 20),
                        ToleratedVolume(ExerciseCode.SKLEK, 12, 48),
                    ),
            )
        assertNotNull(recommend(later).recommended)
    }

    @Test
    fun `neodgovarajuci raspored i oporavak ne otvaraju challenge`() {
        val schedule = V2Samples.schedule + (ScheduleDay.CET to ScheduleSlot.ODMOR)
        val result = recommend(base.copy(schedule = schedule, recoverySafe = false))
        assertTrue(result.bridge)
        assertTrue(result.candidates.all { ReasonCode.READINESS_RED in it.blockedBy })
    }

    @Test
    fun `kandidat koji ne staje ima stvarni novi datum`() {
        val result = recommend(base.copy(targetDate = on.plusWeeks(3)))
        assertFalse(result.bridge)
        assertNotNull(result.recommended)
        assertTrue(ReasonCode.MACROCYCLE_EXTEND in result.reasons)
        assertTrue(result.candidates.all { ReasonCode.MACROCYCLE_EXTEND in it.blockedBy })
        assertTrue(result.candidates.all { it.expectedEnd?.isAfter(on.plusWeeks(3)) == true })
    }

    @Test
    fun `nepouzdana stagnacija ne menja rang i odrzavanje je odvojeno`() {
        val input =
            base.copy(
                evidence = mapOf(Goal.MAX to GoalEvidence(stagnating = true, measurementReliable = false)),
            )
        val result = recommend(input)
        assertEquals(recommend(base).recommended?.goal, result.recommended?.goal)
        assertEquals(result.recommended?.maintenance, result.maintenance)
        assertTrue(result.maintenance.isNotEmpty())
    }

    @Test
    fun `ciljni datum pojacava odgovarajuci cilj samo kad je blizu`() {
        val input = base.copy(targetDate = on.plusWeeks(10), targetGoal = Goal.IZGLED)
        val near = recommend(input).candidates.first { it.goal == Goal.IZGLED }
        val far = recommend(input.copy(targetDate = on.plusWeeks(30))).candidates.first { it.goal == Goal.IZGLED }
        assertEquals(far.score + 2.0, near.score)
    }

    @Test
    fun `jedna poznata dimenzija tolerisane doze je dovoljna za filter`() {
        val input =
            base.copy(
                elbowMode = true,
                elbowPhase = ElbowPhase.L4,
                dipsPhase = DipsPhase.P4,
                tolerated =
                    listOf(
                        ToleratedVolume(ExerciseCode.ZGIB, repsPerSet = 5),
                        ToleratedVolume(ExerciseCode.SKLEK, totalPerSession = 40),
                    ),
            )
        assertNotNull(recommend(input).recommended)
    }
}
