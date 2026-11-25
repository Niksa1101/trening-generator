package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.RecoveryStatus
import java.time.Instant
import java.time.LocalDate

/**
 * T060 (DB 5.1): upiti za ekran "Danas" i `StateReconciler`. Samo čitanje činjenica i uslovni upisi
 * isteka predloga (`... WHERE id = :id AND version = :expectedVersion`, 0 redova = zastarelo, DB 1.9).
 * Dodaje se samo na kraj (README 5).
 */
@Dao
interface TodayDao {
    /** Aktivna stanja povrede (`active_marker = 1`), po regiji najviše jedno. */
    @Query("SELECT * FROM injury_state WHERE active_marker = 1")
    suspend fun activeInjuries(): List<InjuryStateEntity>

    /**
     * DB 5.1: odrađeni treninzi u opsegu bez `sutradan` unosa bola dok traje aktivna epizoda povrede
     * (AT12: bez njega nema automatskog napredovanja L/P faze).
     */
    @Query(
        "SELECT s.local_date FROM session s " +
            "WHERE s.status IN ('completed','partial') AND s.local_date BETWEEN :from AND :to " +
            "AND EXISTS (SELECT 1 FROM injury_state e WHERE e.active_marker = 1 " +
            "AND e.status = 'active' AND e.region = 'elbow') " +
            "AND NOT EXISTS (SELECT 1 FROM pain_log p WHERE p.reference_date = s.local_date " +
            "AND p.moment = 'sutradan' AND p.region = 'elbow') ORDER BY s.local_date",
    )
    suspend fun trainingDatesMissingMorningPain(
        from: LocalDate,
        to: LocalDate,
    ): List<LocalDate>

    /** Najveći unos bola regije u opsegu datuma (uključivo); `null` kad nema unosa. */
    @Query("SELECT MAX(score) FROM pain_log WHERE region = :region AND reference_date BETWEEN :from AND :to")
    suspend fun maxPainScore(
        region: BodyRegion,
        from: LocalDate,
        to: LocalDate,
    ): Int?

    /** Prvi važeći dan ciklusa posle [after] čiji je tip među [dayTypeCodes] (kodovi iz `DayType`). */
    @Query(
        "SELECT MIN(date) FROM plan_day WHERE cycle_id = :cycleId AND layer = 'plan' AND current_marker = 1 " +
            "AND date > :after AND day_type IN (:dayTypeCodes)",
    )
    suspend fun nextDayOfType(
        cycleId: Long,
        after: LocalDate,
        dayTypeCodes: List<String>,
    ): LocalDate?

    // --- istek predloga čija se osnova promenila (StateReconciler) ---

    @Query(
        "UPDATE plan_version SET status = :status, open_marker = NULL, decided_at = :now, decided_by = :by, " +
            "version = version + 1 WHERE id = :id AND version = :expectedVersion",
    )
    suspend fun closePlanVersion(
        id: Long,
        expectedVersion: Int,
        status: DecisionStatus,
        now: Instant,
        by: ChangeSource,
    ): Int

    @Query(
        "UPDATE phase_decision SET status = :status, open_marker = NULL, decided_at = :now, decided_by = :by, " +
            "version = version + 1 WHERE id = :id AND version = :expectedVersion",
    )
    suspend fun closePhaseDecision(
        id: Long,
        expectedVersion: Int,
        status: DecisionStatus,
        now: Instant,
        by: ChangeSource,
    ): Int

    @Query(
        "UPDATE recovery_phase SET status = :status, open_marker = NULL, decided_at = :now, decided_by = :by, " +
            "version = version + 1 WHERE id = :id AND version = :expectedVersion",
    )
    suspend fun closeRecoveryPhase(
        id: Long,
        expectedVersion: Int,
        status: RecoveryStatus,
        now: Instant,
        by: ChangeSource,
    ): Int
}
