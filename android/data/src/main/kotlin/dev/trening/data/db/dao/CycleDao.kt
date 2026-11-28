package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.TemplateId
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

/**
 * DAO za DB 3.3 (ciklus). Dodaje se samo na kraj (README 5).
 *
 * Izmene su optimistične (DB 1.9): `... WHERE id = :id AND version = :version` vraća 0 kad je `version`
 * zastareo. Markeri (`active_marker`, `plan_marker`) se prosleđuju izračunati iz statusa (`EntityMarkers`).
 */
@Dao
interface CycleDao {
    @Insert
    suspend fun insertCycle(entity: CycleEntity): Long

    @Query("SELECT * FROM cycle WHERE id = :id")
    suspend fun cycle(id: Long): CycleEntity?

    /** Jedini aktivan ciklus (status od `testing` do `assessment_required`), ako postoji. */
    @Query("SELECT * FROM cycle WHERE active_marker = 1")
    suspend fun activeCycle(): CycleEntity?

    @Query("SELECT * FROM cycle WHERE active_marker = 1")
    fun observeActiveCycle(): Flow<CycleEntity?>

    /** Svi ciklusi makrociklusa po rednom broju, i odbačeni. */
    @Query("SELECT * FROM cycle WHERE macrocycle_id = :macrocycleId ORDER BY sequence_no, id")
    suspend fun cyclesOf(macrocycleId: Long): List<CycleEntity>

    /** Neodbačeni ciklusi (`plan_marker = 1`) po rednom broju: važeći okvirni plan makrociklusa. */
    @Query("SELECT * FROM cycle WHERE macrocycle_id = :macrocycleId AND plan_marker = 1 ORDER BY sequence_no")
    suspend fun plannedCyclesOf(macrocycleId: Long): List<CycleEntity>

    @Query("SELECT * FROM cycle WHERE macrocycle_id = :macrocycleId AND plan_marker = 1 ORDER BY sequence_no")
    fun observePlannedCyclesOf(macrocycleId: Long): Flow<List<CycleEntity>>

    /** Sledeći neodbačen ciklus posle zadatog rednog broja (kandidat za početnu bateriju iz retesta). */
    @Query(
        "SELECT * FROM cycle WHERE macrocycle_id = :macrocycleId AND plan_marker = 1 AND sequence_no > :sequenceNo " +
            "ORDER BY sequence_no LIMIT 1",
    )
    suspend fun nextPlannedCycle(
        macrocycleId: Long,
        sequenceNo: Int,
    ): CycleEntity?

    @Query("SELECT COUNT(*) FROM cycle WHERE macrocycle_id = :macrocycleId AND status = :status")
    suspend fun countByStatus(
        macrocycleId: Long,
        status: CycleStatus,
    ): Int

    /**
     * Prelaz stanja ciklusa (DB 5.9). `null` datumi i trenuci ostavljaju postojeću vrednost; kursor šablona se
     * čuva tokom `bridge`/`paused`. Vraća 0 kad je `version` zastareo.
     */
    @Query(
        "UPDATE cycle SET status = :status, active_marker = :activeMarker, plan_marker = :planMarker, " +
            "start_date = COALESCE(:startDate, start_date), end_date = COALESCE(:endDate, end_date), " +
            "template_week_cursor = COALESCE(:templateWeekCursor, template_week_cursor), " +
            "activated_at = COALESCE(:activatedAt, activated_at), " +
            "completed_at = COALESCE(:completedAt, completed_at), version = version + 1 " +
            "WHERE id = :id AND version = :version",
    )
    suspend fun updateCycleState(
        id: Long,
        version: Int,
        status: CycleStatus,
        activeMarker: Int?,
        planMarker: Int?,
        startDate: LocalDate? = null,
        endDate: LocalDate? = null,
        templateWeekCursor: Int? = null,
        activatedAt: Instant? = null,
        completedAt: Instant? = null,
    ): Int

    /** Početna baterija ciklusa; za ciklus N+1 to je retest baterija ciklusa N (DB 5.6, bez kopije). */
    @Query(
        "UPDATE cycle SET initial_battery_id = :batteryId, version = version + 1 " +
            "WHERE id = :id AND version = :version",
    )
    suspend fun setInitialBattery(
        id: Long,
        version: Int,
        batteryId: Long?,
    ): Int

    @Query(
        "UPDATE cycle SET retest_battery_id = :batteryId, version = version + 1 " +
            "WHERE id = :id AND version = :version",
    )
    suspend fun setRetestBattery(
        id: Long,
        version: Int,
        batteryId: Long?,
    ): Int

    @Query(
        "UPDATE cycle SET current_plan_version_id = :planVersionId, version = version + 1 " +
            "WHERE id = :id AND version = :version",
    )
    suspend fun setCurrentPlanVersion(
        id: Long,
        version: Int,
        planVersionId: Long?,
    ): Int

    @Query(
        "UPDATE cycle SET evaluation_json = :evaluationJson, evaluated_at = :evaluatedAt, version = version + 1 " +
            "WHERE id = :id AND version = :version",
    )
    suspend fun saveEvaluation(
        id: Long,
        version: Int,
        evaluationJson: String,
        evaluatedAt: Instant,
    ): Int

    @Query(
        "UPDATE cycle SET schedule_snapshot_json = :json, version = version + 1 " +
            "WHERE id = :id AND version = :version",
    )
    suspend fun saveScheduleSnapshot(
        id: Long,
        version: Int,
        json: String,
    ): Int

    /**
     * DB 5.6: posmatranja početne baterije ciklusa; za sledeći ciklus to su rezultati retesta prethodnog
     * (isti redovi, bez kopije).
     */
    @Query(
        "SELECT o.* FROM cycle c JOIN test_observation o ON o.battery_id = c.initial_battery_id " +
            "WHERE c.id = :cycleId ORDER BY o.id",
    )
    suspend fun initialObservations(cycleId: Long): List<TestObservationEntity>

    /** DB 5.4 korak 2: ciklus se potvrđuje samo na verziji na kojoj je predlog računat; 0 redova = `stale`. */
    @Query("UPDATE cycle SET version = version + 1 WHERE id = :id AND version = :expectedVersion")
    suspend fun bumpVersion(
        id: Long,
        expectedVersion: Int,
    ): Int

    /**
     * DB 5.4 korak 8: važeća revizija plana i planirani kraj iz rezultata. Radi se u istoj transakciji posle
     * [bumpVersion], pa ne podiže `version` drugi put.
     */
    @Query(
        "UPDATE cycle SET current_plan_version_id = :planVersionId, planned_end_date = :plannedEndDate " +
            "WHERE id = :id",
    )
    suspend fun applyRevisedPlan(
        id: Long,
        planVersionId: Long,
        plannedEndDate: LocalDate,
    ): Int

    /** Završeni ciklusi (`completed`, `aborted`), najnoviji makrociklus i najviši redni broj prvi (istorija, T065). */
    @Query(
        "SELECT * FROM cycle WHERE status IN ('completed', 'aborted') " +
            "ORDER BY macrocycle_id DESC, sequence_no DESC, id DESC",
    )
    suspend fun closedCycles(): List<CycleEntity>

    // --- baseline plana (T078) ---

    /**
     * Baseline ciklusa (DB 3.3, 5.4): važeća verzija plana, planirani datumi i verzija engine-a pri
     * baseline-u. Optimistic concurrency; 0 = `stale`.
     */
    @Query(
        "UPDATE cycle SET current_plan_version_id = :planVersionId, planned_start_date = :plannedStartDate, " +
            "planned_end_date = :plannedEndDate, engine_version = :engineVersion, version = version + 1 " +
            "WHERE id = :id AND version = :version",
    )
    suspend fun applyBaseline(
        id: Long,
        version: Int,
        planVersionId: Long,
        plannedStartDate: LocalDate,
        plannedEndDate: LocalDate,
        engineVersion: String,
    ): Int

    /** Okvirni datumi ciklusa (pomeranje posle baseline-a prethodnog, PRD 3.1); 0 = `stale`. */
    @Query(
        "UPDATE cycle SET planned_start_date = :plannedStartDate, planned_end_date = :plannedEndDate, " +
            "version = version + 1 WHERE id = :id AND version = :version",
    )
    suspend fun updatePlannedDates(
        id: Long,
        version: Int,
        plannedStartDate: LocalDate,
        plannedEndDate: LocalDate,
    ): Int

    @Query(
        "UPDATE cycle SET macrocycle_revision_id = :revisionId, goal = :goal, template_id = :template, " +
            "template_version = :templateVersion, development_weeks = :developmentWeeks, " +
            "planned_start_date = :start, planned_end_date = :end, version = version + 1 " +
            "WHERE id = :id AND version = :version AND status = 'proposed'",
    )
    suspend fun reviseProvisionalCycle(
        id: Long,
        version: Int,
        revisionId: Long,
        goal: Goal,
        template: TemplateId,
        templateVersion: String,
        developmentWeeks: Int,
        start: LocalDate,
        end: LocalDate,
    ): Int

    @Query(
        "UPDATE cycle SET previous_cycle_id = :previousCycleId, version = version + 1 " +
            "WHERE id = :id AND version = :version AND status = 'proposed'",
    )
    suspend fun setPreviousCycle(
        id: Long,
        version: Int,
        previousCycleId: Long,
    ): Int
}
