package dev.trening.app.feature.wizard

import dev.trening.engine.injury.Restriction
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.Goal
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.WizardStep
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class WizardLogicTest {
    private val today = LocalDate.of(2026, 11, 16)

    private fun answered(
        max: Int,
        izdr: Int,
        izgl: Int,
    ) = WizardPayload(
        goals = GoalsAnswers(answers = mapOf(Goal.MAX to max, Goal.IZDRZLJIVOST to izdr, Goal.IZGLED to izgl)),
    )

    @Test
    fun `nacrt se cuva kao JSON i vraca isti`() {
        val goals = answered(4, 2, 3).goals.copy(preferredTests = setOf(TestCode.Z), mode = GoalMode.MAINTAIN)
        val payload =
            WizardPayload(
                goals = goals,
                state = StateAnswers(limitations = setOf(Limitation.NO_HANG), elbowInjury = true, hashimoto = true),
            ).withPriorityEdit(Goal.MAX, 60)
                .withTolerated(ToleratedEntry(ExerciseCode.ZGIB, repsPerSet = 5))
        assertEquals(payload, WizardPayloadCodec.decode(WizardPayloadCodec.encode(payload)))
    }

    @Test
    fun `pokvaren ili nov JSON daje prazne odgovore, nepoznata polja se ignorisu`() {
        assertEquals(WizardPayload(), WizardPayloadCodec.decode("nije json"))
        assertEquals(WizardPayload(), WizardPayloadCodec.decode("{}"))
        assertEquals(WizardPayload(), WizardPayloadCodec.decode("""{"equipment":{"bar":true}}"""))
    }

    @Test
    fun `prioriteti iz odgovora imaju zbir 100 i 50 posto za polovinu poena`() {
        val payload = answered(max = 4, izdr = 1, izgl = 3)
        assertEquals(100, payload.priorities.values.sum())
        assertEquals(50, payload.priorities.getValue(Goal.MAX))
        assertEquals(100, answered(4, 0, 0).priorities.getValue(Goal.MAX))
    }

    @Test
    fun `svi odgovori 0 daju 34 33 33 i pitanje o najvaznijem cilju`() {
        val zero = answered(0, 0, 0)
        assertEquals(mapOf(Goal.MAX to 34, Goal.IZDRZLJIVOST to 33, Goal.IZGLED to 33), zero.priorities)
        assertTrue(WizardPriorities.needsMostImportant(zero.goals))
        val izgled = zero.withMostImportant(Goal.IZGLED)
        assertEquals(34, izgled.priorities.getValue(Goal.IZGLED))
        assertEquals(100, izgled.priorities.values.sum())
    }

    @Test
    fun `pitanje o najvaznijem cilju samo kad menja predlog`() {
        assertFalse(WizardPriorities.needsMostImportant(answered(4, 1, 0).goals))
        assertTrue(WizardPriorities.needsMostImportant(answered(1, 1, 1).goals))
        assertFalse(WizardPriorities.needsMostImportant(GoalsAnswers()))
    }

    @Test
    fun `izmena proporcije cuva izabranu vrednost i zbir 100 za svaku kombinaciju`() =
        runBlocking {
            checkAll(Arb.int(0..4), Arb.int(0..4), Arb.int(0..4), Arb.int(0..100)) { a, b, c, value ->
                val base = answered(a, b, c).priorities
                Goal.entries.forEach { goal ->
                    val edited = WizardPriorities.edit(base, goal, value)
                    assertEquals(100, edited.values.sum())
                    assertEquals(value, edited.getValue(goal))
                    assertTrue(edited.values.all { it in 0..100 })
                }
            }
        }

    @Test
    fun `izmene se cuvaju u nacrtu i nova ocena ih odbacuje`() {
        val edited = answered(4, 2, 2).withPriorityEdit(Goal.IZGLED, 70)
        assertEquals(70, edited.priorities.getValue(Goal.IZGLED))
        assertEquals(100, edited.priorities.values.sum())
        val restored = WizardPayloadCodec.decode(WizardPayloadCodec.encode(edited))
        assertEquals(edited.priorities, restored.priorities)
        assertNull(edited.withGoalAnswer(Goal.MAX, 0).priorityEdits)
    }

    @Test
    fun `prikaz prioriteta ide od najveceg ka manjem`() {
        val payload = answered(max = 4, izdr = 1, izgl = 3)
        val ranked = WizardPriorities.ranked(payload.priorities, payload.goals).map { it.first }
        assertEquals(listOf(Goal.MAX, Goal.IZGLED, Goal.IZDRZLJIVOST), ranked)
    }

    @Test
    fun `datum cilja`() {
        assertEquals(TargetDate.None, TargetDate.parse("  ", today))
        assertEquals(TargetDate.Valid(LocalDate.of(2027, 6, 15)), TargetDate.parse("15.6.2027.", today))
        assertEquals(TargetDate.Valid(LocalDate.of(2027, 6, 15)), TargetDate.parse("15.06.2027", today))
        assertEquals(TargetDate.Malformed, TargetDate.parse("sutra", today))
        assertEquals(TargetDate.Malformed, TargetDate.parse("31.2.2027", today))
        assertEquals(TargetDate.NotInFuture, TargetDate.parse("16.11.2026", today))
        assertEquals(TargetDate.NotInFuture, TargetDate.parse("1.1.2020", today))
    }

    @Test
    fun `koraci i brojanje, tolerated samo uz lakat`() {
        val noElbow = WizardPayload()
        val elbow = WizardPayload(state = StateAnswers(elbowInjury = true))
        assertFalse(WizardStep.TOLERATED in WizardFlow.steps(noElbow))
        assertTrue(WizardStep.TOLERATED in WizardFlow.steps(elbow))
        assertEquals(9, WizardFlow.total(noElbow))
        assertEquals(10, WizardFlow.total(elbow))
        assertEquals(WizardStep.EQUIPMENT, WizardFlow.next(WizardStep.STATE, noElbow))
        assertEquals(WizardStep.TOLERATED, WizardFlow.next(WizardStep.STATE, elbow))
        assertEquals(WizardStep.STATE, WizardFlow.previous(WizardStep.EQUIPMENT, noElbow))
        assertEquals(WizardStep.TOLERATED, WizardFlow.previous(WizardStep.EQUIPMENT, elbow))
        assertNull(WizardFlow.previous(WizardStep.GOALS, noElbow))
        assertEquals(3, WizardFlow.position(WizardStep.STATE, noElbow))
        assertEquals(4, WizardFlow.position(WizardStep.TOLERATED, elbow))
        assertEquals(WizardStep.GOALS, WizardFlow.parse("nepoznato"))
        assertEquals(WizardStep.STATE, WizardFlow.parse("state"))
    }

    @Test
    fun `dalje na ciljevima trazi sva tri odgovora i ispravan datum`() {
        assertFalse(WizardFlow.canProceed(WizardStep.GOALS, WizardPayload(), today))
        val ok = answered(1, 2, 3)
        assertTrue(WizardFlow.canProceed(WizardStep.GOALS, ok, today))
        val badDate = ok.copy(goals = ok.goals.copy(targetDateText = "juce"))
        assertFalse(WizardFlow.canProceed(WizardStep.GOALS, badDate, today))
        val goodDate = ok.copy(goals = ok.goals.copy(targetDateText = "1.1.2027"))
        assertTrue(WizardFlow.canProceed(WizardStep.GOALS, goodDate, today))
        assertTrue(WizardFlow.canProceed(WizardStep.PRIORITIES, WizardPayload(), today))
        assertFalse(WizardFlow.canProceed(WizardStep.EQUIPMENT, ok, today))
    }

    @Test
    fun `tolerisane doze, nula znaci nije uneto i ogranicenje izbacuje vezbe`() {
        val elbow = WizardPayload(state = StateAnswers(elbowInjury = true))
        val withDose =
            elbow
                .withTolerated(ToleratedEntry(ExerciseCode.SKLEK, totalPerSession = 170))
                .withTolerated(ToleratedEntry(ExerciseCode.ZGIB, repsPerSet = 5))
                .withTolerated(ToleratedEntry(ExerciseCode.AUSTRALIJSKI_ZGIB, repsPerSet = 10))
        assertEquals(
            listOf(
                ToleratedVolume(ExerciseCode.ZGIB, repsPerSet = 5),
                ToleratedVolume(ExerciseCode.AUSTRALIJSKI_ZGIB, repsPerSet = 10),
                ToleratedVolume(ExerciseCode.SKLEK, totalPerSession = 170),
            ),
            withDose.toleratedVolumes,
        )
        assertEquals(2, withDose.withTolerated(ToleratedEntry(ExerciseCode.ZGIB)).tolerated.size)
        val noPushups = withDose.withLimitation(Limitation.NO_PUSHUPS, true)
        assertFalse(noPushups.toleratedVolumes.any { it.exercise == ExerciseCode.SKLEK })
        val noHang = withDose.withLimitation(Limitation.NO_HANG, true)
        assertFalse(noHang.toleratedVolumes.any { it.exercise == ExerciseCode.ZGIB })
        assertTrue(noHang.toleratedVolumes.any { it.exercise == ExerciseCode.AUSTRALIJSKI_ZGIB })
    }

    @Test
    fun `bez lakta nema tolerisanih doza ni ako su ostale u nacrtu`() {
        val payload =
            WizardPayload(state = StateAnswers(elbowInjury = true))
                .withTolerated(ToleratedEntry(ExerciseCode.ZGIB, repsPerSet = 5))
        val off = payload.copy(state = payload.state.copy(elbowInjury = false))
        assertTrue(off.toleratedVolumes.isEmpty())
        assertEquals(1, off.tolerated.size)
    }

    @Test
    fun `ogranicenja postaju pravila engine-a`() {
        val payload = WizardPayload(state = StateAnswers(limitations = setOf(Limitation.NO_HANG, Limitation.NO_DIPS)))
        assertEquals(
            listOf(
                Restriction(RestrictionKind.FORBID_HANG),
                Restriction(RestrictionKind.FORBID_FAMILY, family = ExerciseFamily.PROPADANJE),
            ),
            payload.restrictions,
        )
    }

    @Test
    fun `Hashimoto ne menja nijedan izlaz koji ide u plan`() {
        val base =
            answered(4, 2, 1)
                .copy(state = StateAnswers(limitations = setOf(Limitation.NO_DIPS), elbowInjury = true))
                .withTolerated(ToleratedEntry(ExerciseCode.ZGIB, repsPerSet = 5))
                .withTolerated(ToleratedEntry(ExerciseCode.SKLEK, totalPerSession = 100))
        val variants =
            listOf(
                base,
                base.copy(state = base.state.copy(hashimoto = true)),
                base.copy(state = base.state.copy(hashimoto = true, thyroidStatus = ThyroidStatus.UNREGULATED)),
                base.copy(state = base.state.copy(hashimoto = true, thyroidStatus = ThyroidStatus.STABLE)),
            )
        variants.forEach {
            assertEquals(base.priorities, it.priorities)
            assertEquals(base.restrictions, it.restrictions)
            assertEquals(base.toleratedVolumes, it.toleratedVolumes)
            assertEquals(WizardFlow.steps(base), WizardFlow.steps(it))
        }
    }
}
