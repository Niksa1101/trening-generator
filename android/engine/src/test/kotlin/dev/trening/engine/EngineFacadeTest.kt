package dev.trening.engine

import dev.trening.engine.V2Samples.config
import dev.trening.engine.V2Samples.on
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.TestCode
import dev.trening.engine.state.Events
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import dev.trening.engine.state.TransitionResult
import dev.trening.engine.today.NextActionKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.assertThrows

/**
 * Fasada (TECH 4.4, D105): svaki stub baca `NotImplementedError` sa tiketom koji ga implementira, a
 * `applySpecialization` je identitet. Kad tiket zameni stub, brise svoj red iz `stubs` (i dodaje svoje testove).
 */
class EngineFacadeTest {
    private val s = V2Samples

    private val stubs: List<Triple<String, String, () -> Any>> =
        listOf(
            Triple("buildWeek", "T074") { Engine.buildWeek(s.weekInput, config, on) },
            Triple("generateCycle", "T068") { Engine.generateCycle(s.cycleInput) },
            Triple("recomputeFrom", "T068") { Engine.recomputeFrom(s.cycleInput, on, s.history) },
        )

    @TestFactory
    fun `stub baca NotImplementedError sa tiketom`(): List<DynamicTest> =
        stubs.map { (name, ticket, call) ->
            DynamicTest.dynamicTest("$name -> $ticket") {
                val e = assertThrows<NotImplementedError> { call() }
                assertTrue(e.message.orEmpty().endsWith(ticket), "$name: ${e.message}")
            }
        }

    @Test
    fun `resolveNextAction delegira na today resolver`() {
        val out = Engine.resolveNextAction(s.todaySnapshot, on)
        assertEquals(NextActionKind.CONTINUE_SETUP, out.kind)
    }

    @Test
    fun `resolveTests delegira na resolver testova`() {
        val out = Engine.resolveTests(s.testResolutionInput, config, on)
        assertTrue(out.tests.isNotEmpty())
        assertEquals(10, out.trainingMaxes.first { it.baseCode == TestCode.Z }.trainingMax)
    }

    @Test
    fun `recommendNextCycle delegira na periodizaciju`() {
        val out = Engine.recommendNextCycle(s.nextCycleInput, config, on)
        assertTrue(out.recommended != null)
        assertTrue(out.candidates.isNotEmpty())
    }

    @Test
    fun `evaluateRetestReadiness delegira na spremnost za retest`() {
        val out = Engine.evaluateRetestReadiness(s.retestInput, config, on)
        assertEquals(RetestReadiness.DEFER, out.decision)
        assertEquals(listOf(TestCode.Z), out.deferredTests)
    }

    @Test
    fun `evaluateInjury delegira na injury engine`() {
        val out = Engine.evaluateInjury(s.injuryInput, config, on)
        assertTrue(out.constraints.hardStop)
        assertTrue(out.assessmentRequired)
    }

    @Test
    fun `transition je spojen na tabele stanja`() {
        val out = Engine.transition(Machine.CYCLE, State("testing"), Events.Cycle.BEGIN_TRAINING, s.guards)
        assertEquals(TransitionResult.Allowed(State("training")), out)
    }

    @Test
    fun `validatePlan delegira na finalni validator`() {
        val out = Engine.validatePlan(s.planDraft, s.safety, config)
        assertEquals(s.planDraft.days, out.draft.days)
        assertEquals(emptyList<Any>(), out.modifications)
    }

    @Test
    fun `applySpecialization je identitet dok T049 i T050 ne stignu`() {
        val out = Engine.applySpecialization(s.weekDraft, s.specializationInput, config)
        assertSame(s.weekDraft, out.draft)
        assertEquals(emptyList<Any>(), out.modifications)
    }
}
