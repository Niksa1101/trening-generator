package dev.trening.data.repo

import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.db.mapper.NO_CONDITIONS_HASH
import dev.trening.data.tx.StaleStateException
import dev.trening.data.tx.TransitionCommand
import dev.trening.data.tx.TransitionKeys
import dev.trening.data.tx.TransitionRunner
import dev.trening.data.tx.VersionedState
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.fromCode
import dev.trening.engine.state.Events
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import dev.trening.engine.templates.TEST_DEFS
import dev.trening.engine.trainingmax.TEST_PROTOCOL_VERSION
import dev.trening.engine.trainingmax.estimatedMax
import dev.trening.engine.trainingmax.normalizeBandLabel
import dev.trening.engine.trainingmax.testComparability
import dev.trening.engine.trainingmax.testConditionsKey
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Najveci dozvoljeni opsezi (DB 3.4): ponavljanja 0-500, beep nivo 0-100, RIR 0-5. */
private const val MAX_REPS = 500
private const val MAX_LEVEL = 100
private const val MAX_RIR = 5

/**
 * Rezultat jednog testa koji se upisuje u bateriju (PRD F2.2, F2.3, F19.2). Beep ([TestProtocol.BEEP]) nosi
 * [level] (nivo, bez RIR-a), ostali protokoli [reps] i neobavezan [rir]. [paused] i [bandLabel] ulaze u kljuc
 * uslova (F19.1); [bodyMassG] je masa tog dana ako je korisnik beleži.
 */
data class TestResultDraft(
    val code: TestCode,
    val protocol: TestProtocol,
    val exercise: ExerciseCode,
    val paused: Boolean = false,
    val reps: Int? = null,
    val level: Int? = null,
    val rir: Int? = null,
    val bandLabel: String? = null,
    val bodyMassG: Int? = null,
) {
    init {
        val beep = protocol == TestProtocol.BEEP
        require(beep == (level != null) && beep == (reps == null)) { "Beep traži nivo, ostalo ponavljanja" }
        require(reps == null || reps in 0..MAX_REPS) { "Ponavljanja van 0-$MAX_REPS" }
        require(level == null || level in 0..MAX_LEVEL) { "Nivo van 0-$MAX_LEVEL" }
        require(rir == null || (rir in 0..MAX_RIR && !beep)) { "RIR van 0-$MAX_RIR ili uz beep nivo" }
    }
}

/** Ishod upisa rezultata. */
sealed interface TestResultOutcome {
    data class Saved(
        val observation: TestObservationEntity,
    ) : TestResultOutcome

    /** Baterija je zakljucana ili otkazana: posmatranja se ne menjaju (DB 3.4, `imm_test_observation_locked`). */
    data object BatteryClosed : TestResultOutcome

    data object NoBattery : TestResultOutcome

    data object NotAllowed : TestResultOutcome
}

/**
 * Upis rezultata test nedelje (T063, DB 3.4): jedan red po `(baterija, test)`, izmena dok baterija nije
 * zakljucana, prva izmena pokrece bateriju `planned -> in_progress` kroz `TransitionRunner` (T051). Procena
 * (`estimated_max = reps + RIR`), kljuc uslova i uporedivost dolaze iz `:engine` (nikad PR, F19.2).
 */
class TestObservationRepository(
    private val database: TreningDatabase,
) {
    private val tests = database.testDao()
    private val runner = TransitionRunner(database)

    suspend fun batteryOn(date: LocalDate): TestBatteryEntity? = tests.batteryCovering(date)

    suspend fun observations(batteryId: Long): List<TestObservationEntity> = tests.observationsOf(batteryId)

    /** Prethodna zakljucana baterija i njeni zapisi (ulaz `previous` za `resolveTests`). */
    suspend fun previousLocked(batteryId: Long): Pair<TestBatteryEntity, List<TestObservationEntity>>? =
        tests.latestLockedBatteryBefore(batteryId)?.let { it to tests.observationsOf(it.id) }

    /**
     * Upisuje (ili menja) rezultat. Prvi upis pokrece bateriju. Zakljucana baterija se ne menja: vraca
     * [TestResultOutcome.BatteryClosed] i ne upisuje nista.
     */
    suspend fun save(
        batteryId: Long,
        date: LocalDate,
        draft: TestResultDraft,
        now: Instant,
        zone: ZoneId = ZoneId.systemDefault(),
    ): TestResultOutcome =
        try {
            database.withTransaction { write(batteryId, date, draft, now, zone) }
        } catch (rejected: SQLiteConstraintException) {
            // Trigger zakljucavanja: baterija je zakljucana u medjuvremenu. Druge greske idu dalje.
            val status = tests.battery(batteryId)?.status
            if (status == TestBatteryStatus.LOCKED || status == TestBatteryStatus.CANCELLED) {
                TestResultOutcome.BatteryClosed
            } else {
                throw rejected
            }
        }

    private suspend fun write(
        batteryId: Long,
        date: LocalDate,
        draft: TestResultDraft,
        now: Instant,
        zone: ZoneId,
    ): TestResultOutcome {
        val battery = tests.battery(batteryId) ?: return TestResultOutcome.NoBattery
        if (battery.status == TestBatteryStatus.LOCKED || battery.status == TestBatteryStatus.CANCELLED) {
            return TestResultOutcome.BatteryClosed
        }
        if (battery.kind.isRetest && (date != LocalDate.ofInstant(now, zone) || !allowedRetest(battery, date, draft))) {
            return TestResultOutcome.NotAllowed
        }
        startIfPlanned(battery, date, now)
        val band = normalizeBandLabel(draft.bandLabel)
        val key = testConditionsKey(draft.code, draft.protocol, draft.exercise, draft.paused, bandLabel = band)
        val previous =
            if (battery.kind.isRetest) {
                database
                    .cycleDao()
                    .cycle(battery.cycleId)
                    ?.initialBatteryId
                    ?.let { tests.observation(it, draft.code) }
                    ?.takeIf { it.resultStatus == TestResultStatus.OBSERVED }
            } else {
                tests.previousObservedObservation(draft.code, batteryId)
            }
        val existing = tests.observation(batteryId, draft.code)
        val entity =
            TestObservationEntity(
                id = existing?.id ?: 0,
                batteryId = batteryId,
                referenceObservationId = previous?.id,
                testCode = draft.code,
                protocolCode = draft.protocol.code,
                protocolVersion = TEST_PROTOCOL_VERSION,
                exerciseCode = draft.exercise.code,
                method = draft.protocol,
                resultStatus = TestResultStatus.OBSERVED,
                observedReps = draft.reps,
                observedLevel = draft.level,
                reportedRir = draft.rir,
                estimatedMax = draft.reps?.let { estimatedMax(it, draft.rir) },
                bandLabel = band,
                bodyMassG = draft.bodyMassG,
                conditionsHash = key,
                comparability =
                    testComparability(
                        previousProtocol = previous?.method,
                        previousKey = previous?.conditionsHash?.takeIf { it != NO_CONDITIONS_HASH },
                        protocol = draft.protocol,
                        key = key,
                    ),
                observedAt = now,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            )
        val saved =
            if (existing == null) {
                entity.copy(id = tests.insertTestObservation(entity))
            } else {
                check(tests.updateTestObservation(entity) == 1) { "Zapis testa je nestao tokom izmene" }
                entity
            }
        return TestResultOutcome.Saved(saved)
    }

    private suspend fun allowedRetest(
        battery: TestBatteryEntity,
        date: LocalDate,
        draft: TestResultDraft,
    ): Boolean {
        val definition = TEST_DEFS[draft.code] ?: return false
        val cycle = database.cycleDao().cycle(battery.cycleId) ?: return false
        return date in battery.startDate..battery.endDate &&
            cycle.status == CycleStatus.RETESTING &&
            cycle.retestBatteryId == battery.id &&
            battery.retestProtocols()[draft.code] == draft.protocol &&
            draft.exercise == definition.exercise &&
            draft.paused == definition.paused &&
            (draft.protocol !in setOf(TestProtocol.SUBMAKS_RIR, TestProtocol.KALIBRACIJA) || draft.rir != null) &&
            draft.code !in RetestRepository(database).blockedOn(battery, date)
    }

    /** `planned -> in_progress` (DB 5.9); ponovljen ili zakasneli poziv je bezopasan (isti kljuc, zastarela verzija). */
    private suspend fun startIfPlanned(
        battery: TestBatteryEntity,
        date: LocalDate,
        now: Instant,
    ) {
        if (battery.status != TestBatteryStatus.PLANNED) return
        val target = State(TestBatteryStatus.IN_PROGRESS.code)
        try {
            runner.run(
                command =
                    TransitionCommand(
                        idempotencyKey =
                            TransitionKeys.automatic(Machine.TEST_BATTERY, battery.id, target, date, battery.version),
                        name = "TestBattery.${Events.TestBattery.START.code}",
                        machine = Machine.TEST_BATTERY,
                        entityId = battery.id,
                        expectedVersion = battery.version,
                        event = Events.TestBattery.START,
                        source = ChangeSource.USER,
                        occurredAt = now,
                        localDate = date,
                    ),
                load = { tests.battery(battery.id)?.let { VersionedState(State(it.status.code), it.version) } },
                update = { to, expected ->
                    val status = checkNotNull(fromCode<TestBatteryStatus>(to.code))
                    tests.updateBatteryState(battery.id, expected, status)
                },
            )
        } catch (stale: StaleStateException) {
            // Neko je vec pokrenuo ili zakljucao bateriju: upis ispod proverava stanje iz baze.
        }
    }
}
