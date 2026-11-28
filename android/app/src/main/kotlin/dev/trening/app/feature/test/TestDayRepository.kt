package dev.trening.app.feature.test

import dev.trening.app.di.SessionContainer
import dev.trening.app.domain.plan.GenerateCyclePlanUseCase
import dev.trening.app.time.AppClock
import dev.trening.data.db.mapper.ScheduleJson
import dev.trening.data.db.mapper.symptoms
import dev.trening.data.db.mapper.toProfile
import dev.trening.data.db.mapper.toRestriction
import dev.trening.data.db.mapper.toTestRecord
import dev.trening.data.repo.LockInitialTestsResult
import dev.trening.data.repo.TestResultDraft
import dev.trening.data.repo.TestResultOutcome
import dev.trening.data.repo.isRetest
import dev.trening.data.repo.requiredTestCodes
import dev.trening.engine.injury.InjuryInput
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.injury.evaluateInjury
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DataSource
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.safety.stopsSession
import dev.trening.engine.templates.TEST_DEFS
import dev.trening.engine.trainingmax.TestRecord
import dev.trening.engine.trainingmax.forbiddenTestCodes
import java.time.LocalDate

/** Ishod ucitavanja ekrana. */
internal sealed interface TestDayLoad {
    /** Za datum nema test nedelje. */
    data object NoBattery : TestDayLoad

    /** Raspored ili podaci ne dozvoljavaju test nedelju (npr. lakat varijanta bez upper dana). */
    data object Problem : TestDayLoad

    data class Ready(
        val model: TestDayModel,
    ) : TestDayLoad
}

/** Ishod upisa. */
internal enum class SaveOutcome { SAVED, LOCKED, NO_BATTERY, INVALID }

/** Unos jednog rezultata sa ekrana (ili iz beep tajmera). */
internal data class ResultEntry(
    val reps: Int? = null,
    val level: Int? = null,
    val rir: Int? = null,
    val bandLabel: String? = null,
)

/** Opseg mase u gramima (DB 3.1 `body_metric.mass_g`: 30-250 kg). */
internal val BODY_MASS_RANGE_G = 30_000..250_000

/**
 * Citanje i upis ekrana TestDan (T063). Jedini put kojim se rezultat testa upisuje iz aplikacije: koriste ga ekran
 * testa i beep blok na ekranu Trening, pa isti nivo uvek zavrsi u istoj bateriji. Stanje je baza.
 */
internal class TestDayRepository(
    private val session: SessionContainer,
    private val clock: AppClock,
) {
    private val observations get() = session.testObservationRepository

    val safetyChanges get() = session.injuryDao.observeUnresolvedSafetyEvents()

    fun readinessChanges(date: LocalDate) = session.sessionDao.observeReadinessOn(date)

    suspend fun blockedTests(): Set<TestCode> {
        val events = session.injuryDao.unresolvedSafetyEvents()
        if (events.any { it.action == SafetyAction.STOP_SESSION || it.action == SafetyAction.URGENT_CARE }) {
            return TEST_DEFS.keys
        }
        val constraints =
            events.filter { it.action == SafetyAction.STOP_AFFECTED }.map { event ->
                evaluateInjury(
                    InjuryInput(event.region ?: BodyRegion.OTHER, symptoms = event.symptoms()),
                    RuleConfigs.current,
                    clock.today(),
                ).constraints
            }
        val blocked =
            TEST_DEFS
                .filterValues { test ->
                    constraints.any { it.stopsSession() || it.forbids(test.exercise) }
                }.keys
        return blocked + session.retestRepository.blockedTests(clock.today())
    }

    suspend fun load(
        date: LocalDate,
        review: Boolean = false,
    ): TestDayLoad {
        val battery = observations.batteryOn(date) ?: return TestDayLoad.NoBattery
        val cycle = session.cycleDao.cycle(battery.cycleId) ?: return TestDayLoad.NoBattery
        val profile = session.profileDao.trainingProfile()
        if (!battery.kind.isRetest &&
            (profile?.medicalTrainingRestriction == true || profile?.thyroidStatus == ThyroidStatus.UNREGULATED)
        ) {
            return TestDayLoad.Problem
        }
        val zone = clock.zone()
        val today = clock.today()
        val evaluatedOn = battery.lockedAt?.atZone(zone)?.toLocalDate() ?: today
        val safety =
            SafetyConstraints(
                restrictions = session.profileDao.activeUserRestrictions(evaluatedOn).map { it.toRestriction() },
            )
        val forbidden = safety.forbiddenTestCodes()
        val storedCodes = battery.requiredTestCodes() ?: TEST_DEFS.keys
        val config: RuleConfig =
            runCatching { profile?.toProfile()?.ruleOverrides?.applyTo(RuleConfigs.current) }.getOrNull()
                ?: RuleConfigs.current
        val schedule =
            (cycle.scheduleSnapshotJson ?: profile?.scheduleJson)?.let {
                runCatching { ScheduleJson.decode(it) }.getOrNull()
            }
        val injury = session.injuryDao.activeInjury(BodyRegion.ELBOW)
        val retest = battery.kind.isRetest
        val previousCycle = cycle.previousCycleId?.let { session.cycleDao.cycle(it) }
        val previous: List<TestRecord> =
            if (retest || previousCycle?.status == CycleStatus.ABORTED) {
                emptyList()
            } else {
                observations
                    .previousLocked(battery.id)
                    ?.let { (locked, rows) ->
                        val day = locked.lockedAt?.atZone(zone)?.toLocalDate() ?: locked.endDate
                        rows.map { it.toTestRecord(it.observedAt?.atZone(zone)?.toLocalDate() ?: day) }
                    }.orEmpty()
            }
        val nextGoal =
            if (retest) {
                session.cycleDao
                    .nextPlannedCycle(
                        cycle.macrocycleId,
                        cycle.sequenceNo,
                    )?.goal
            } else {
                null
            }
        val input =
            TestDayInput(
                date = date,
                battery = battery,
                requiredCodes = storedCodes - forbidden.toSet(),
                goal = cycle.goal,
                nextGoal = nextGoal,
                elbowMode = injury != null,
                elbowPhase = injury?.currentLPhase,
                dipsPhase = injury?.currentPPhase,
                schedule = schedule,
                observations = observations.observations(battery.id),
                previous = previous,
                bodyMassG = session.profileDao.bodyMetric(date)?.massG,
                config = config,
                zone = zone,
                review = review,
                forbiddenTests = forbidden,
                evaluatedOn = today,
            )
        return try {
            TestDayLoad.Ready(buildTestDay(input))
        } catch (problem: EngineException) {
            TestDayLoad.Problem
        }
    }

    suspend fun lockInitialResults(model: TestDayModel): LockInitialTestsResult {
        val generator = GenerateCyclePlanUseCase(session, clock)
        return session.lockInitialTestBatteryRepository.lock(
            batteryId = model.batteryId,
            expectedVersion = model.batteryVersion,
            now = clock.now(),
            today = clock.today(),
            generate = generator::invoke,
        )
    }

    suspend fun lockRetestResults(
        model: TestDayModel,
        deferRemaining: Boolean,
    ): Boolean =
        session.retestRepository.lock(model.batteryId, model.batteryVersion, clock.today(), clock.now(), deferRemaining)

    /** Upisuje rezultat kartice; unos mora odgovarati protokolu (beep nivo, ostalo ponavljanja i RIR). */
    suspend fun save(
        date: LocalDate,
        card: TestCard,
        entry: ResultEntry,
    ): SaveOutcome {
        if (card.needsRir && entry.rir == null) return SaveOutcome.INVALID
        return write(date, card.code, card.protocol, card.exercise, card.paused, entry)
    }

    /**
     * Beep test zavrsen ("Nisam stigao"): poslednji zavrseni nivo se upisuje automatski (F2.3); ispravka je
     * obican ponovni unos dok baterija nije zakljucana.
     */
    suspend fun recordBeep(
        date: LocalDate,
        code: TestCode,
        completedLevel: Int,
    ): SaveOutcome {
        val def = TEST_DEFS[code] ?: return SaveOutcome.INVALID
        if (def.protocol != TestProtocol.BEEP) return SaveOutcome.INVALID
        return write(date, code, TestProtocol.BEEP, def.exercise, false, ResultEntry(level = completedLevel))
    }

    /** Neobavezna telesna masa dana (F19.1), `body_metric`; vraca `false` van dozvoljenog opsega. */
    suspend fun saveBodyMass(
        date: LocalDate,
        grams: Int,
    ): Boolean {
        if (grams !in BODY_MASS_RANGE_G) return false
        session.profileDao.upsertBodyMetric(date, grams, DataSource.MANUAL, clock.now())
        return true
    }

    private suspend fun write(
        date: LocalDate,
        code: TestCode,
        protocol: TestProtocol,
        exercise: ExerciseCode,
        paused: Boolean,
        entry: ResultEntry,
    ): SaveOutcome {
        val battery = observations.batteryOn(date) ?: return SaveOutcome.NO_BATTERY
        if (battery.kind.isRetest && (clock.today() != date || !canEditRetest(date, code))) return SaveOutcome.INVALID
        val profile = session.profileDao.trainingProfile()
        val safety =
            SafetyConstraints(
                restrictions = session.profileDao.activeUserRestrictions(clock.today()).map { it.toRestriction() },
            )
        if (profile?.medicalTrainingRestriction == true || profile?.thyroidStatus == ThyroidStatus.UNREGULATED ||
            safety.forbids(exercise)
        ) {
            return SaveOutcome.INVALID
        }
        val draft =
            try {
                TestResultDraft(
                    code = code,
                    protocol = protocol,
                    exercise = exercise,
                    paused = paused,
                    reps = entry.reps,
                    level = entry.level,
                    rir = entry.rir,
                    bandLabel = entry.bandLabel,
                    bodyMassG = session.profileDao.bodyMetric(date)?.massG,
                )
            } catch (invalid: IllegalArgumentException) {
                return SaveOutcome.INVALID
            }
        return when (observations.save(battery.id, date, draft, clock.now(), clock.zone())) {
            is TestResultOutcome.Saved -> SaveOutcome.SAVED
            TestResultOutcome.BatteryClosed -> SaveOutcome.LOCKED
            TestResultOutcome.NoBattery -> SaveOutcome.NO_BATTERY
            TestResultOutcome.NotAllowed -> SaveOutcome.INVALID
        }
    }

    private suspend fun canEditRetest(
        date: LocalDate,
        code: TestCode,
    ): Boolean {
        val model = (load(date, review = false) as? TestDayLoad.Ready)?.model ?: return false
        return !model.entriesClosed && model.cards.any { it.code == code } && code !in blockedTests()
    }
}
