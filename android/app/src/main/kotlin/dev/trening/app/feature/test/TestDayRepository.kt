package dev.trening.app.feature.test

import dev.trening.app.di.SessionContainer
import dev.trening.app.domain.plan.GenerateCyclePlanUseCase
import dev.trening.app.time.AppClock
import dev.trening.data.db.mapper.ScheduleJson
import dev.trening.data.db.mapper.toProfile
import dev.trening.data.db.mapper.toRestriction
import dev.trening.data.db.mapper.toTestRecord
import dev.trening.data.repo.LockInitialTestsResult
import dev.trening.data.repo.TestResultDraft
import dev.trening.data.repo.TestResultOutcome
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DataSource
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.templates.TEST_DEFS
import dev.trening.engine.trainingmax.TestRecord
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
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

    suspend fun load(
        date: LocalDate,
        review: Boolean = false,
    ): TestDayLoad {
        val battery = observations.batteryOn(date) ?: return TestDayLoad.NoBattery
        val cycle = session.cycleDao.cycle(battery.cycleId) ?: return TestDayLoad.NoBattery
        val profile = session.profileDao.trainingProfile()
        if (profile?.medicalTrainingRestriction == true || profile?.thyroidStatus == ThyroidStatus.UNREGULATED) {
            return TestDayLoad.Problem
        }
        val safety =
            SafetyConstraints(restrictions = session.profileDao.activeUserRestrictions(date).map { it.toRestriction() })
        val storedCodes = parseRequiredCodes(battery.requiredCodesJson) ?: TEST_DEFS.keys
        val allowed =
            storedCodes.filterTo(mutableSetOf()) { code ->
                TEST_DEFS[code]?.let { !safety.forbids(it.exercise) } ==
                    true
            }
        val config: RuleConfig =
            runCatching { profile?.toProfile()?.ruleOverrides?.applyTo(RuleConfigs.current) }.getOrNull()
                ?: RuleConfigs.current
        val schedule =
            (cycle.scheduleSnapshotJson ?: profile?.scheduleJson)?.let {
                runCatching { ScheduleJson.decode(it) }.getOrNull()
            }
        val injury = session.injuryDao.activeInjury(BodyRegion.ELBOW)
        val zone = clock.zone()
        val previous: List<TestRecord> =
            observations
                .previousLocked(battery.id)
                ?.let { (locked, rows) ->
                    val day = locked.lockedAt?.atZone(zone)?.toLocalDate() ?: locked.endDate
                    rows.map { it.toTestRecord(it.observedAt?.atZone(zone)?.toLocalDate() ?: day) }
                }.orEmpty()
        val input =
            TestDayInput(
                date = date,
                battery = battery,
                requiredCodes = allowed,
                goal = cycle.goal,
                nextGoal = null,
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
        val profile = session.profileDao.trainingProfile()
        val safety =
            SafetyConstraints(restrictions = session.profileDao.activeUserRestrictions(date).map { it.toRestriction() })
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
        return when (observations.save(battery.id, date, draft, clock.now())) {
            is TestResultOutcome.Saved -> SaveOutcome.SAVED
            TestResultOutcome.BatteryClosed -> SaveOutcome.LOCKED
            TestResultOutcome.NoBattery -> SaveOutcome.NO_BATTERY
        }
    }
}

/**
 * `required_codes_json` (DB 3.4) je JSON niz kodova testova; nepoznat oblik ili prazan niz znaci "nepoznato"
 * i ne sakriva nijedan test.
 */
internal fun parseRequiredCodes(json: String): Set<TestCode>? {
    val element = runCatching { Json.parseToJsonElement(json) }.getOrNull()
    val array = element as? JsonArray ?: return null
    val codes =
        array.mapNotNull { item ->
            val raw =
                when (item) {
                    is JsonPrimitive -> item.contentOrNull
                    is JsonObject -> ((item["testCode"] ?: item["code"]) as? JsonPrimitive)?.contentOrNull
                    else -> null
                }
            TestCode.entries.firstOrNull { it.code == raw }
        }
    return codes.toSet().takeIf { it.isNotEmpty() }
}
