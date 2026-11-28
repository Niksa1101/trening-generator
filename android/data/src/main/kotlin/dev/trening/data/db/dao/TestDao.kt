package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.db.entity.TrainingMaxRevisionEntity
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

/**
 * DAO za DB 3.4 (baterije testova, posmatranja, training max). Dodaje se samo na kraj (README 5).
 *
 * Optimistične izmene (DB 1.9) vraćaju 0 kad je `version` zastareo. Posmatranja zaključane baterije se ne mogu
 * menjati ni brisati (`imm_test_observation_locked`); ispravka ide kroz reviziju training max-a (DB 5.8).
 */
@Dao
interface TestDao {
    @Insert
    suspend fun insertTestBattery(entity: TestBatteryEntity): Long

    @Insert
    suspend fun insertTestObservation(entity: TestObservationEntity): Long

    @Insert
    suspend fun insertTrainingMaxRevision(entity: TrainingMaxRevisionEntity): Long

    // Baterije

    @Query("SELECT * FROM test_battery WHERE id = :id")
    suspend fun battery(id: Long): TestBatteryEntity?

    /** Baterija sa svim posmatranjima (jedna transakcija). */
    @Transaction
    @Query("SELECT * FROM test_battery WHERE id = :id")
    suspend fun batteryWithObservations(id: Long): TestBatteryWithObservations?

    @Transaction
    @Query("SELECT * FROM test_battery WHERE id = :id")
    fun observeBatteryWithObservations(id: Long): Flow<TestBatteryWithObservations?>

    @Query("SELECT * FROM test_battery WHERE cycle_id = :cycleId ORDER BY id")
    suspend fun batteriesOfCycle(cycleId: Long): List<TestBatteryEntity>

    /** Najnovija baterija zadate vrste u ciklusu koja nije otkazana. */
    @Query(
        "SELECT * FROM test_battery WHERE cycle_id = :cycleId AND kind = :kind AND status <> 'cancelled' " +
            "ORDER BY id DESC LIMIT 1",
    )
    suspend fun latestBattery(
        cycleId: Long,
        kind: TestBatteryKind,
    ): TestBatteryEntity?

    /**
     * Prelaz stanja baterije (DB 5.9). `locked_at` mora biti postavljen ako i samo ako je status `locked`
     * (trigger `chk_test_battery_locked_at`). Posle zaključavanja posmatranja su nepromenljiva.
     */
    @Query(
        "UPDATE test_battery SET status = :status, locked_at = :lockedAt, version = version + 1 " +
            "WHERE id = :id AND version = :version",
    )
    suspend fun updateBatteryState(
        id: Long,
        version: Int,
        status: TestBatteryStatus,
        lockedAt: Instant? = null,
    ): Int

    @Query(
        "UPDATE test_battery SET readiness_outcome = :outcome, readiness_evaluated_at = :evaluatedAt, " +
            "version = version + 1 WHERE id = :id AND version = :version",
    )
    suspend fun setReadiness(
        id: Long,
        version: Int,
        outcome: RetestReadiness,
        evaluatedAt: Instant,
    ): Int

    @Query(
        "UPDATE test_battery SET required_codes_json = :requiredCodesJson, version = version + 1 " +
            "WHERE id = :id AND version = :version",
    )
    suspend fun setRequiredCodes(
        id: Long,
        version: Int,
        requiredCodesJson: String,
    ): Int

    // Posmatranja

    @Query("SELECT * FROM test_observation WHERE id = :id")
    suspend fun observation(id: Long): TestObservationEntity?

    @Query("SELECT * FROM test_observation WHERE battery_id = :batteryId ORDER BY id")
    suspend fun observationsOf(batteryId: Long): List<TestObservationEntity>

    @Query("SELECT * FROM test_observation WHERE battery_id = :batteryId AND test_code = :testCode")
    suspend fun observation(
        batteryId: Long,
        testCode: TestCode,
    ): TestObservationEntity?

    /** Izmena posmatranja dok baterija nije zaključana (`imm_test_observation_locked`). */
    @Update
    suspend fun updateTestObservation(entity: TestObservationEntity): Int

    @Query("DELETE FROM test_observation WHERE id = :id")
    suspend fun deleteTestObservation(id: Long): Int

    /** Napredak testa kroz vreme (indeks `(test_code, observed_at)`). */
    @Query(
        "SELECT * FROM test_observation WHERE test_code = :testCode AND observed_at IS NOT NULL " +
            "ORDER BY observed_at, id",
    )
    suspend fun observationHistory(testCode: TestCode): List<TestObservationEntity>

    // Training max

    @Query("SELECT * FROM training_max_revision WHERE id = :id")
    suspend fun trainingMaxRevision(id: Long): TrainingMaxRevisionEntity?

    /** Važeći TM za bazu na dan: poslednji `confirmed` sa `effective_from <= :date` (DB 3.4). */
    @Query(
        "SELECT * FROM training_max_revision WHERE base_code = :baseCode AND status = 'confirmed' " +
            "AND effective_from <= :date ORDER BY effective_from DESC, id DESC LIMIT 1",
    )
    suspend fun currentTrainingMax(
        baseCode: TestCode,
        date: LocalDate,
    ): TrainingMaxRevisionEntity?

    /** Važeći TM po svakoj bazi na dan (jedan red po `base_code`). */
    @Query(CURRENT_TRAINING_MAXES)
    suspend fun currentTrainingMaxes(date: LocalDate): List<TrainingMaxRevisionEntity>

    @Query(CURRENT_TRAINING_MAXES)
    fun observeCurrentTrainingMaxes(date: LocalDate): Flow<List<TrainingMaxRevisionEntity>>

    /** Otvoreni predlozi TM-a (`open_marker = 1`, status `proposed`), po bazi. */
    @Query("SELECT * FROM training_max_revision WHERE open_marker = 1 ORDER BY base_code")
    suspend fun openTrainingMaxProposals(): List<TrainingMaxRevisionEntity>

    @Query("SELECT * FROM training_max_revision WHERE open_marker = 1 ORDER BY base_code")
    fun observeOpenTrainingMaxProposals(): Flow<List<TrainingMaxRevisionEntity>>

    @Query("SELECT * FROM training_max_revision WHERE base_code = :baseCode AND open_marker = 1")
    suspend fun openTrainingMaxProposal(baseCode: TestCode): TrainingMaxRevisionEntity?

    /** Istorija revizija baze, najnovija prva. */
    @Query("SELECT * FROM training_max_revision WHERE base_code = :baseCode ORDER BY effective_from DESC, id DESC")
    suspend fun trainingMaxHistory(baseCode: TestCode): List<TrainingMaxRevisionEntity>

    /** Odluka o predlogu TM-a: status, marker i trenutak odluke; potvrđen red je posle nepromenljiv. */
    @Query(
        "UPDATE training_max_revision SET status = :status, open_marker = :openMarker, decided_at = :decidedAt, " +
            "version = version + 1 WHERE id = :id AND version = :version",
    )
    suspend fun decideTrainingMax(
        id: Long,
        version: Int,
        status: DecisionStatus,
        openMarker: Int?,
        decidedAt: Instant,
    ): Int

    // Test dan (T063): baterija po datumu, prethodni zapis i prethodna zakljucana baterija

    /** Najnovija baterija koja nije otkazana i cije se razdoblje `[start_date, end_date]` poklapa sa datumom. */
    @Query(
        "SELECT * FROM test_battery WHERE start_date <= :date AND end_date >= :date AND status <> 'cancelled' " +
            "ORDER BY id DESC LIMIT 1",
    )
    suspend fun batteryCovering(date: LocalDate): TestBatteryEntity?

    /** Poslednja zakljucana baterija pre [batteryId]: izvor ponovne upotrebe rezultata (F19.3 PK). */
    @Query(
        "SELECT * FROM test_battery WHERE id < :batteryId AND status = 'locked' ORDER BY id DESC LIMIT 1",
    )
    suspend fun latestLockedBatteryBefore(batteryId: Long): TestBatteryEntity?

    /** Poslednji uradjeni zapis testa u ranijim baterijama: referenca za uporedivost (F19.1). */
    @Query(
        "SELECT o.* FROM test_observation o WHERE o.test_code = :testCode AND o.result_status = 'observed' " +
            "AND o.battery_id < :batteryId ORDER BY o.battery_id DESC, o.id DESC LIMIT 1",
    )
    suspend fun previousObservedObservation(
        testCode: TestCode,
        batteryId: Long,
    ): TestObservationEntity?

    @Query(
        "UPDATE test_battery SET kind = 'partial_retest', version = version + 1 " +
            "WHERE id = :id AND version = :version AND kind = 'retest' AND status IN ('planned', 'in_progress')",
    )
    suspend fun markRetestPartial(
        id: Long,
        version: Int,
    ): Int

    private companion object {
        const val CURRENT_TRAINING_MAXES =
            "SELECT t.* FROM training_max_revision t WHERE t.status = 'confirmed' AND t.effective_from <= :date " +
                "AND t.id = (SELECT t2.id FROM training_max_revision t2 WHERE t2.base_code = t.base_code " +
                "AND t2.status = 'confirmed' AND t2.effective_from <= :date " +
                "ORDER BY t2.effective_from DESC, t2.id DESC LIMIT 1) ORDER BY t.base_code"
    }
}
