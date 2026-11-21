package dev.trening.engine.readiness

import dev.trening.engine.Engine
import dev.trening.engine.injury.Restriction
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.Side
import dev.trening.engine.model.TestCode
import dev.trening.engine.rules.RuleConfigs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class RetestReadinessTest {
    private val on = LocalDate.of(2026, 11, 20)
    private val config = RuleConfigs.V1
    private val well = CheckIn(on, sleepHours = 8.0, sleepQuality = 5, energy = 5, fatigue = 1, stress = 1)
    private val tolerated = listOf(2L, 4L, 6L).map { SessionTolerance(on.minusDays(it), toleratedWell = true) }
    private val elbowSafety = SafetyConstraints(elbowPhase = ElbowPhase.L2, dipsPhase = DipsPhase.P1)

    private fun input(
        vararg tests: TestCode,
        checkIn: CheckIn? = well,
        sessions: List<SessionTolerance> = tolerated,
        elbow: Boolean = false,
        safety: SafetyConstraints? = null,
    ) = RetestInput(
        checkIn = checkIn,
        recentSessions = sessions,
        elbowMode = elbow,
        safety = safety,
        plannedTests = tests.toList(),
    )

    private fun run(input: RetestInput) = Engine.evaluateRetestReadiness(input, config, on)

    private fun session(
        daysAgo: Long,
        exercise: ExerciseCode,
        well: Boolean,
    ) = SessionTolerance(
        on.minusDays(daysAgo),
        toleratedWell = well,
        comparison = SessionComparisonKey("v", 1, listOf(MovementConditions(exercise))),
    )

    @Test
    fun `svi uslovi ispunjeni daju standardni test i deterministican izlaz`() {
        val input = input(TestCode.Z, TestCode.S, TestCode.B, TestCode.BUR)
        val outcome = run(input)
        assertEquals(RetestReadiness.STANDARD, outcome.decision)
        assertEquals(listOf(TestCode.Z, TestCode.S, TestCode.B, TestCode.BUR), outcome.testsToRun)
        assertTrue(outcome.missingConditions.isEmpty() && outcome.deferredTests.isEmpty())
        assertTrue(outcome.reasons.isEmpty() && outcome.submaximalTests.isEmpty())
        assertFalse(outcome.recommendAssessment)
        assertEquals(outcome, evaluateRetestReadiness(input, config, on))
    }

    @Test
    fun `AT13 bez check-ina i pregleda sesija nema obaveznog testa`() {
        val noCheckIn = run(input(TestCode.Z, checkIn = null))
        assertEquals(RetestReadiness.DEFER, noCheckIn.decision)
        assertEquals(listOf(ReasonCode.MISSING_CHECK_IN), noCheckIn.missingConditions)
        assertEquals(listOf(TestCode.Z), noCheckIn.deferredTests)
        assertTrue(noCheckIn.testsToRun.isEmpty())
        assertEquals(listOf(ReasonCode.RETEST_DEFERRED), noCheckIn.reasons)
        val stale = run(input(TestCode.Z, checkIn = well.copy(date = on.minusDays(1))))
        assertEquals(RetestReadiness.DEFER, stale.decision)
        val noSessions = run(input(TestCode.Z, sessions = emptyList()))
        assertEquals(RetestReadiness.DEFER, noSessions.decision)
        assertEquals(listOf(ReasonCode.MISSING_CHECK_IN), noSessions.missingConditions)
    }

    @Test
    fun `jedan zuti signal daje submaksimalni test`() {
        val outcome = run(input(TestCode.Z, TestCode.S, checkIn = well.copy(sleepHours = 5.5)))
        assertEquals(RetestReadiness.SUBMAXIMAL, outcome.decision)
        assertEquals(listOf(TestCode.Z, TestCode.S), outcome.submaximalTests)
        assertEquals(listOf(ReasonCode.READINESS_YELLOW_SINGLE, ReasonCode.RETEST_SUBMAX), outcome.reasons)
        val pain = well.copy(pain = listOf(RegionPain(BodyRegion.KNEE, Side.LEVI, 1)))
        assertEquals(RetestReadiness.SUBMAXIMAL, run(input(TestCode.S, checkIn = pain)).decision)
    }

    @Test
    fun `nestabilan sistemski oporavak odlaze test`() {
        val multi = run(input(TestCode.Z, checkIn = well.copy(sleepHours = 5.0, energy = 2)))
        assertEquals(RetestReadiness.DEFER, multi.decision)
        assertEquals(listOf(ReasonCode.READINESS_YELLOW_MULTI), multi.missingConditions)
        val bad = listOf(2L, 4L, 6L).map { SessionTolerance(on.minusDays(it), toleratedWell = it == 6L) }
        val poor = run(input(TestCode.Z, sessions = bad))
        assertTrue(ReasonCode.READINESS_YELLOW_MULTI in poor.missingConditions)
        val heavy = (1L..2L).map { well.copy(date = on.minusDays(it), fatigue = 4) }
        val fatigue =
            RetestInput(
                well.copy(fatigue = 5),
                tolerated,
                plannedTests = listOf(TestCode.Z),
                recentCheckIns = heavy,
            )
        assertEquals(listOf(ReasonCode.READINESS_YELLOW_MULTI), run(fatigue).missingConditions)
    }

    @Test
    fun `retest preskace namerno smanjene i danasnje sesije`() {
        val sessions =
            tolerated +
                session(1, ExerciseCode.ZGIB, false).copy(intentionallyModified = true) +
                session(0, ExerciseCode.ZGIB, false)
        val outcome = run(input(TestCode.Z, sessions = sessions))
        assertEquals(RetestReadiness.STANDARD, outcome.decision)
        assertTrue(outcome.missingConditions.isEmpty())
    }

    @Test
    fun `povišen jutarnji puls iz lične baze računa se kao zuti signal`() {
        val base =
            (1L..8L).map {
                well.copy(date = on.minusDays(it + 2), restingHeartRate = 55, restingHeartRateReliable = true)
            }
        val today = well.copy(restingHeartRate = 62, restingHeartRateReliable = true)
        val one = RetestInput(today, tolerated, plannedTests = listOf(TestCode.Z), recentCheckIns = base)
        assertEquals(RetestReadiness.SUBMAXIMAL, run(one).decision)
        val two = one.copy(checkIn = today.copy(sleepHours = 5.0))
        assertEquals(RetestReadiness.DEFER, run(two).decision)
    }

    @Test
    fun `bolest i novi simptomi ne dozvoljavaju test ni bridge`() {
        val illness = run(input(TestCode.Z, checkIn = well.copy(newSymptoms = listOf(SafetySymptom.ACUTE_ILLNESS))))
        assertEquals(listOf(ReasonCode.READINESS_RED), illness.missingConditions)
        assertFalse(illness.recommendAssessment)
        val tiredInput = input(TestCode.Z, checkIn = well.copy(unusualFatigue = true))
        val tired = run(tiredInput.copy(recheckSlotAvailable = false))
        assertEquals(RetestReadiness.DEFER, tired.decision)
        val symptom = run(input(TestCode.Z, checkIn = well.copy(newSymptoms = listOf(SafetySymptom.TINGLING))))
        assertEquals(RetestReadiness.DEFER, symptom.decision)
        assertEquals(listOf(ReasonCode.SAFETY_STOP), symptom.missingConditions)
        assertTrue(symptom.recommendAssessment)
        val stopped = run(input(TestCode.Z, safety = SafetyConstraints(hardStop = true)))
        assertEquals(RetestReadiness.DEFER, stopped.decision)
        val seek = SafetyConstraints(actions = listOf(SafetyAction.SEEK_ASSESSMENT))
        assertTrue(run(input(TestCode.Z, safety = seek)).recommendAssessment)
    }

    @Test
    fun `pogoršanje lokalnog bola ili funkcije odlaze test i predlaze procenu`() {
        val worse = well.copy(pain = listOf(RegionPain(BodyRegion.SHOULDER, Side.LEVI, 5)))
        val outcome = run(input(TestCode.S, checkIn = worse))
        assertEquals(RetestReadiness.DEFER, outcome.decision)
        assertEquals(listOf(ReasonCode.LOCAL_PAIN), outcome.missingConditions)
        assertTrue(outcome.recommendAssessment)
        val before = well.copy(date = on.minusDays(1), pain = listOf(RegionPain(BodyRegion.KNEE, Side.DESNI, 0)))
        val jump =
            RetestInput(
                well.copy(pain = listOf(RegionPain(BodyRegion.KNEE, Side.DESNI, 3))),
                tolerated,
                plannedTests = listOf(TestCode.S),
                recentCheckIns = listOf(before),
            )
        assertEquals(listOf(ReasonCode.LOCAL_PAIN), run(jump).missingConditions)
        val function = run(input(TestCode.S, checkIn = well.copy(functionLoss = FunctionLoss.SIGNIFICANT)))
        assertEquals(listOf(ReasonCode.LOCAL_PAIN), function.missingConditions)
    }

    @Test
    fun `aktivna povreda bez unosa bola u check-inu traži podatak`() {
        val input = input(TestCode.Z).copy(activeInjuryRegions = listOf(BodyRegion.WRIST))
        assertEquals(listOf(ReasonCode.MISSING_CHECK_IN), run(input).missingConditions)
        val checked = well.copy(pain = listOf(RegionPain(BodyRegion.WRIST, Side.LEVI, 0)))
        assertEquals(RetestReadiness.STANDARD, run(input.copy(checkIn = checked)).decision)
        val elbowMissing = run(input(TestCode.Z, elbow = true, safety = elbowSafety))
        assertEquals(listOf(ReasonCode.MISSING_CHECK_IN), elbowMissing.missingConditions)
    }

    @Test
    fun `AT13 delimičan retest ostavlja netolerisan pokret odloženim`() {
        val sessions =
            listOf(
                session(2, ExerciseCode.ZGIB, well = false),
                session(4, ExerciseCode.SKLEK, well = true),
                session(6, ExerciseCode.SKLEK, well = true),
            )
        val outcome = run(input(TestCode.Z, TestCode.Zs, TestCode.S, TestCode.BEEP_S, sessions = sessions))
        assertEquals(RetestReadiness.PARTIAL, outcome.decision)
        assertEquals(listOf(TestCode.Z, TestCode.Zs), outcome.deferredTests)
        assertEquals(listOf(TestCode.S, TestCode.BEEP_S), outcome.testsToRun)
        assertEquals(listOf(ReasonCode.INJURY_TOLERATED_REFERENCE), outcome.missingConditions)
        assertEquals(listOf(ReasonCode.RETEST_PARTIAL), outcome.reasons)
    }

    @Test
    fun `sesija bez zapisanog pokreta važi za sve testove`() {
        val bad = listOf(SessionTolerance(on.minusDays(1), toleratedWell = false))
        val outcome = run(input(TestCode.Z, sessions = bad))
        assertEquals(RetestReadiness.DEFER, outcome.decision)
        assertEquals(listOf(ReasonCode.INJURY_TOLERATED_REFERENCE), outcome.missingConditions)
        val future = bad + SessionTolerance(on.plusDays(1), toleratedWell = true)
        assertEquals(RetestReadiness.DEFER, run(input(TestCode.Z, sessions = future)).decision)
    }

    @Test
    fun `zabranjen maksimalni test ostaje zabranjen u lakat rezimu bez obzira na kalendar`() {
        val outcome =
            run(
                input(
                    TestCode.AZ,
                    TestCode.P,
                    TestCode.Ps,
                    TestCode.Z,
                    TestCode.S,
                    elbow = true,
                    safety = elbowSafety,
                    checkIn = well.copy(pain = listOf(RegionPain(BodyRegion.ELBOW, Side.DESNI, 0))),
                ),
            )
        assertEquals(RetestReadiness.PARTIAL, outcome.decision)
        assertEquals(listOf(TestCode.AZ, TestCode.P, TestCode.Ps), outcome.deferredTests)
        assertEquals(listOf(TestCode.Z, TestCode.S), outcome.testsToRun)
        assertEquals(listOf(TestCode.Z), outcome.submaximalTests)
        assertTrue(ReasonCode.INJURY_FORBIDDEN_FAMILY in outcome.missingConditions)
    }

    @Test
    fun `propadanje sme tek u fazi P4 a bez faze u lakat rezimu važi P0`() {
        val pain = well.copy(pain = listOf(RegionPain(BodyRegion.ELBOW, Side.DESNI, 0)))
        val p4 = SafetyConstraints(elbowPhase = ElbowPhase.L4, dipsPhase = DipsPhase.P4)
        val allowed = run(input(TestCode.P, elbow = true, safety = p4, checkIn = pain))
        assertEquals(RetestReadiness.SUBMAXIMAL, allowed.decision)
        val noPhase = run(input(TestCode.P, elbow = true, checkIn = pain))
        assertEquals(RetestReadiness.BRIDGE, noPhase.decision)
        val healthy = run(input(TestCode.P))
        assertEquals(RetestReadiness.STANDARD, healthy.decision)
    }

    @Test
    fun `kad je sve zabranjeno bridge sa postojecim maksimumom ako bezbedna doza postoji`() {
        val pain = well.copy(pain = listOf(RegionPain(BodyRegion.ELBOW, Side.DESNI, 0)))
        val forbidden = input(TestCode.AZ, TestCode.P, elbow = true, safety = elbowSafety, checkIn = pain)
        val bridge = run(forbidden)
        assertEquals(RetestReadiness.BRIDGE, bridge.decision)
        assertTrue(bridge.testsToRun.isEmpty())
        assertEquals(listOf(TestCode.AZ, TestCode.P), bridge.deferredTests)
        assertEquals(listOf(ReasonCode.INJURY_FORBIDDEN_FAMILY), bridge.missingConditions)
        assertEquals(listOf(ReasonCode.BRIDGE_ENTRY), bridge.reasons)
        assertEquals(RetestReadiness.DEFER, run(forbidden.copy(safeDoseAvailable = false)).decision)
    }

    @Test
    fun `bez slota za ponovnu procenu nesigurno stanje prelazi u bridge, ali ne kad postoji akutni signal`() {
        val unfit = input(TestCode.Z, checkIn = well.copy(sleepHours = 5.0, energy = 2))
        assertEquals(RetestReadiness.DEFER, run(unfit).decision)
        assertEquals(RetestReadiness.BRIDGE, run(unfit.copy(recheckSlotAvailable = false)).decision)
        val noDose = unfit.copy(recheckSlotAvailable = false, safeDoseAvailable = false)
        assertEquals(RetestReadiness.DEFER, run(noDose).decision)
        val acute = input(TestCode.Z, checkIn = well.copy(newSymptoms = listOf(SafetySymptom.NUMBNESS)))
        assertEquals(RetestReadiness.DEFER, run(acute.copy(recheckSlotAvailable = false)).decision)
    }

    @Test
    fun `ograničenja i zabranjeni testovi iz ulaza blokiraju test`() {
        val restricted =
            SafetyConstraints(restrictions = listOf(Restriction(RestrictionKind.FORBID_EXERCISE, ExerciseCode.ZGIB)))
        val outcome = run(input(TestCode.Z, TestCode.S, safety = restricted))
        assertEquals(RetestReadiness.PARTIAL, outcome.decision)
        assertEquals(listOf(TestCode.Z), outcome.deferredTests)
        val banned = run(input(TestCode.S, TestCode.A).copy(forbiddenTests = listOf(TestCode.A)))
        assertEquals(listOf(TestCode.A), banned.deferredTests)
        val stop = SafetyConstraints(actions = listOf(SafetyAction.STOP_SESSION))
        assertEquals(RetestReadiness.DEFER, run(input(TestCode.S, safety = stop)).decision)
    }

    @Test
    fun `bez planiranih testova odluka zavisi samo od uslova`() {
        assertEquals(RetestReadiness.STANDARD, run(input()).decision)
        assertEquals(RetestReadiness.DEFER, run(input(checkIn = null)).decision)
        assertEquals(listOf(TestCode.Z), run(input(TestCode.Z, TestCode.Z)).testsToRun)
    }

    @Test
    fun `neispravan check-in baca gresku`() {
        assertThrows(EngineException::class.java) { run(input(TestCode.Z, checkIn = well.copy(energy = 9))) }
    }
}
