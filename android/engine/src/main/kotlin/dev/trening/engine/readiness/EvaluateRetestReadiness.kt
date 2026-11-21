package dev.trening.engine.readiness

import dev.trening.engine.bases.ELBOW_NOT_TESTED
import dev.trening.engine.bases.RIR_CODES
import dev.trening.engine.catalog.EXERCISES
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.TestCode
import dev.trening.engine.provenance.EngineStamps
import dev.trening.engine.rules.RuleConfig
import java.time.LocalDate

private val DIPS_TESTS = listOf(TestCode.P, TestCode.Ps, TestCode.BEEP_P, TestCode.P_GUMA)

/** Test se meri na vežbi koja ga predstavlja; ostalo se izvodi iz kataloga (prva vežba sa tom bazom). */
private val CANONICAL: Map<TestCode, ExerciseCode> =
    mapOf(
        TestCode.Z to ExerciseCode.ZGIB,
        TestCode.Zs to ExerciseCode.ZGIB,
        TestCode.BEEP_Z to ExerciseCode.ZGIB,
        TestCode.N to ExerciseCode.NEUTRALNI_ZGIB,
        TestCode.Ns to ExerciseCode.NEUTRALNI_ZGIB,
        TestCode.A to ExerciseCode.AUSTRALIJSKI_ZGIB,
        TestCode.AZ to ExerciseCode.APSOLUTNI_ZGIB,
        TestCode.P to ExerciseCode.PROPADANJE,
        TestCode.Ps to ExerciseCode.PROPADANJE,
        TestCode.BEEP_P to ExerciseCode.PROPADANJE,
        TestCode.P_GUMA to ExerciseCode.PROPADANJE,
        TestCode.S to ExerciseCode.SKLEK,
        TestCode.BEEP_S to ExerciseCode.SKLEK,
    )

/** Baza pokreta kome test pripada (Zs i BEEP_Z mere isti pokret kao Z). */
private val MOVEMENT_BASE: Map<TestCode, TestCode> =
    mapOf(
        TestCode.Zs to TestCode.Z,
        TestCode.BEEP_Z to TestCode.Z,
        TestCode.Ns to TestCode.N,
        TestCode.Ps to TestCode.P,
        TestCode.BEEP_P to TestCode.P,
        TestCode.P_GUMA to TestCode.P,
        TestCode.BEEP_S to TestCode.S,
    )

private enum class Block { FORBIDDEN, NOT_TOLERATED }

/**
 * Spremnost za retest (PRD F18.2). Ne iznuđuje test: kad uslovi nisu ispunjeni, predlaže odlaganje, delimičan
 * test ili `bridge` bez novog testa. Zabranjen maksimalni test ostaje zabranjen bez obzira na kalendar.
 */
fun evaluateRetestReadiness(
    input: RetestInput,
    config: RuleConfig,
    on: LocalDate,
): RetestOutcome {
    val checkIn = input.checkIn?.takeIf { it.date == on }?.verify()
    val history =
        input.recentCheckIns
            .filter { it.date < on }
            .sortedByDescending { it.date }
            .distinctBy { it.date }
    val window =
        input.recentSessions
            .filter { it.date <= on }
            .sortedByDescending { it.date }
            .distinctBy { it.date }
            .take(config.trend.windowSessions)
    val regions =
        (input.activeInjuryRegions + listOfNotNull(BodyRegion.ELBOW.takeIf { input.elbowMode })).distinct()
    val unchecked = regions.filter { region -> checkIn?.pain?.none { it.region == region } != false }

    val signals =
        checkIn?.let {
            it.systemicYellowSignals(config.readiness) +
                if (elevatedRestingHeartRate(it, history, config.readiness)) 1 else 0
        } ?: 0
    val poorTolerance =
        window.size == config.trend.windowSessions &&
            window.count { !it.toleratedWell } >= config.trend.badSessionsInWindow
    val unstable =
        signals >= config.readiness.yellowMultiSignals ||
            poorTolerance ||
            consecutiveFatigue(history + listOfNotNull(checkIn), on, config.readiness)
    val safety = input.safety
    val newSymptoms = checkIn?.newSymptoms.orEmpty()
    val safetySignal =
        newSymptoms.any { it != SafetySymptom.ACUTE_ILLNESS } ||
            safety?.hardStop == true ||
            safety?.actions.orEmpty().isNotEmpty()
    val illness = checkIn?.unusualFatigue == true || SafetySymptom.ACUTE_ILLNESS in newSymptoms
    val localWorse =
        worseningPainRegions(checkIn, history).isNotEmpty() || checkIn?.functionLoss == FunctionLoss.SIGNIFICANT

    // Uslovi koji važe za svaki test; svaki nezadovoljen se prijavljuje.
    val missing =
        buildList {
            if (checkIn == null || unchecked.isNotEmpty() || window.isEmpty()) add(ReasonCode.MISSING_CHECK_IN)
            if (unstable) add(ReasonCode.READINESS_YELLOW_MULTI)
            if (illness) add(ReasonCode.READINESS_RED)
            if (safetySignal) add(ReasonCode.SAFETY_STOP)
            if (localWorse) add(ReasonCode.LOCAL_PAIN)
        }
    val severe = illness || safetySignal
    val planned = input.plannedTests.distinct()
    val blocks = planned.mapNotNull { test -> blockFor(test, input, window)?.let { test to it } }.toMap()
    val run = if (missing.isEmpty()) planned.filter { it !in blocks } else emptyList()
    val deferred = planned - run.toSet()
    val onlyForbidden = missing.isEmpty() && blocks.isNotEmpty() && blocks.values.all { it == Block.FORBIDDEN }
    val testConditions =
        blocks.values.distinct().map {
            if (it == Block.FORBIDDEN) ReasonCode.INJURY_FORBIDDEN_FAMILY else ReasonCode.INJURY_TOLERATED_REFERENCE
        }

    val noRun = missing.isNotEmpty() || (planned.isNotEmpty() && run.isEmpty())
    val gentle = signals > 0 || currentlyPainfulRegions(checkIn).isNotEmpty()
    val submax = run.filter { gentle || (input.elbowMode && it in RIR_CODES) }
    val decision =
        when {
            noRun && !severe && input.safeDoseAvailable && (onlyForbidden || !input.recheckSlotAvailable) ->
                RetestReadiness.BRIDGE
            noRun -> RetestReadiness.DEFER
            deferred.isNotEmpty() -> RetestReadiness.PARTIAL
            submax.isNotEmpty() -> RetestReadiness.SUBMAXIMAL
            else -> RetestReadiness.STANDARD
        }
    val reasons =
        buildList {
            if (signals == 1 && missing.isEmpty()) add(ReasonCode.READINESS_YELLOW_SINGLE)
            when (decision) {
                RetestReadiness.DEFER -> add(ReasonCode.RETEST_DEFERRED)
                RetestReadiness.BRIDGE -> add(ReasonCode.BRIDGE_ENTRY)
                RetestReadiness.PARTIAL -> add(ReasonCode.RETEST_PARTIAL)
                RetestReadiness.SUBMAXIMAL -> add(ReasonCode.RETEST_SUBMAX)
                RetestReadiness.STANDARD -> Unit
            }
        }
    return RetestOutcome(
        decision = decision,
        missingConditions = (missing + testConditions).distinct(),
        deferredTests = deferred,
        stamp = EngineStamps.create(RetestInput.serializer(), input, config, on),
        testsToRun = run,
        submaximalTests = submax,
        reasons = reasons,
        recommendAssessment = safetySignal || localWorse,
    )
}

/** Zabrana važi i u kalendaru (lakat režim, faza, ograničenja); netolerisan pokret se može ponovo proveriti. */
private fun blockFor(
    test: TestCode,
    input: RetestInput,
    window: List<SessionTolerance>,
): Block? {
    val dipsPhase = input.safety?.dipsPhase ?: DipsPhase.P0.takeIf { input.elbowMode }
    val dipsLocked = test in DIPS_TESTS && dipsPhase != null && dipsPhase != DipsPhase.P4
    val banned =
        test in input.forbiddenTests ||
            (input.elbowMode && test in ELBOW_NOT_TESTED) ||
            dipsLocked ||
            movementFor(test)?.let { input.safety?.forbids(it) } == true
    return when {
        banned -> Block.FORBIDDEN
        window.isNotEmpty() && !isTolerated(test, window) -> Block.NOT_TOLERATED
        else -> null
    }
}

private fun movementFor(test: TestCode): ExerciseCode? =
    CANONICAL[test] ?: EXERCISES.values.firstOrNull { it.defaultBase == test }?.code

/** Poslednja sesija sa tim pokretom (ili poslednja uopšte, kad pokret nije zapisan) mora biti dobro podnesena. */
private fun isTolerated(
    test: TestCode,
    window: List<SessionTolerance>,
): Boolean {
    val base = MOVEMENT_BASE[test] ?: test
    val specific =
        window.firstOrNull { session ->
            session.comparison
                ?.movements
                .orEmpty()
                .any { getExercise(it.exercise).defaultBase == base }
        }
    return (specific ?: window.firstOrNull())?.toleratedWell == true
}
