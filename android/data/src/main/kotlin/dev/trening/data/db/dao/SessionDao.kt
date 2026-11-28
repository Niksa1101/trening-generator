package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.ReadinessLogEntity
import dev.trening.data.db.entity.RehabLogEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.mapper.withSafetyDose
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RehabKind
import dev.trening.engine.model.SessionEndReason
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

// T032 (DB 3.6): sesija, serije, izmene, check-in i rehab. Dodaje se samo na kraj (README 5).
@Dao
interface SessionDao {
    @Insert
    suspend fun insertSession(entity: SessionEntity): Long

    @Insert
    suspend fun insertSetLog(entity: SetLogEntity): Long

    @Insert
    suspend fun insertPlanAdjustment(entity: PlanAdjustmentEntity): Long

    @Insert
    suspend fun insertReadinessLog(entity: ReadinessLogEntity): Long

    @Insert
    suspend fun insertRehabLog(entity: RehabLogEntity): Long

    // --- sesija ---

    @Query("SELECT * FROM session WHERE id = :id")
    suspend fun session(id: Long): SessionEntity?

    /** Sesija za lokalni dan (unique `local_date`); `null` = dan je `planned` bez reda. */
    @Query("SELECT * FROM session WHERE local_date = :date")
    suspend fun sessionOn(date: LocalDate): SessionEntity?

    @Query("SELECT * FROM session WHERE cycle_id = :cycleId AND local_date BETWEEN :from AND :to ORDER BY local_date")
    suspend fun sessionsInRange(
        cycleId: Long,
        from: LocalDate,
        to: LocalDate,
    ): List<SessionEntity>

    /** Opšti upis (celog reda); prelaze stanja i `version` proverava komanda (T034). Vraća broj izmenjenih redova. */
    @Update
    suspend fun updateSession(entity: SessionEntity): Int

    // --- snapshot sesije (kopija dana sa `layer = session`, D91) ---

    @Query("SELECT * FROM plan_day WHERE session_id = :sessionId AND layer = 'session'")
    suspend fun snapshotDay(sessionId: Long): PlanDayEntity?

    /** Snapshot sa blokovima i stavkama (čita se preko `toGeneratedDay`, `EngineStorageJson`, D121). */
    @Transaction
    @Query("SELECT * FROM plan_day WHERE session_id = :sessionId AND layer = 'session'")
    suspend fun storedSnapshotOfSession(sessionId: Long): PlanDayWithBlocks?

    /** Izvorni snapshot ostaje zamrznut. Bezbednosne izmene doze važe za preostali rad. */
    @Transaction
    suspend fun snapshotOfSession(sessionId: Long): PlanDayWithBlocks? =
        storedSnapshotOfSession(sessionId)?.withSafetyDose(safetyDoseAdjustments(sessionId))

    /** Stavke snapshot-a, po bloku pa po poziciji (cilj za `set_log`). */
    @Query(
        "SELECT i.* FROM plan_day d JOIN plan_block b ON b.plan_day_id = d.id " +
            "JOIN plan_item i ON i.plan_block_id = b.id " +
            "WHERE d.session_id = :sessionId AND d.layer = 'session' ORDER BY b.position, i.position",
    )
    suspend fun snapshotItems(sessionId: Long): List<PlanItemEntity>

    /**
     * Regeneracija neodrađenog snapshot-a (DB 5.2): briše dan (kaskadno blokovi, stavke i njihove izmene). Za
     * započet snapshot trigger prekida. Izmene na nivou sesije briše [deleteAdjustmentsOfSession].
     */
    @Query("DELETE FROM plan_day WHERE session_id = :sessionId AND layer = 'session'")
    suspend fun deleteSnapshot(sessionId: Long): Int

    // --- serije ---

    /**
     * Upis serije (DB 5.3): upsert po `(plan_item_id, set_index)`, pa dupli tap daje isti red. `logged_at` i cilj
     * ostaju od prvog upisa. Kada se preskočena serija prvi put čekira, upisuje se tada važeći cilj.
     * Guard (stavka iz otvorene sesije, opseg `set_index`, `cancelled_from_set`) proverava
     * `RecordSet` u istoj transakciji. Produkcioni pozivaoci koriste `RecordSet`.
     */
    @Query(
        "INSERT INTO set_log (plan_item_id, session_id, set_index, target_reps, target_duration_sec, " +
            "actual_reps, actual_duration_sec, done, skip_reason, rir, is_rir_reference, technique_ok, load_g, " +
            "support_height_cm, band_label, logged_at, updated_at) " +
            "VALUES (:planItemId, :sessionId, :setIndex, :targetReps, :targetDurationSec, :actualReps, " +
            ":actualDurationSec, :done, :skipReason, :rir, :isRirReference, :techniqueOk, :loadG, " +
            ":supportHeightCm, :bandLabel, :loggedAt, :updatedAt) " +
            "ON CONFLICT (plan_item_id, set_index) DO UPDATE SET " +
            "target_reps = CASE WHEN set_log.done = 0 AND excluded.done = 1 " +
            "THEN excluded.target_reps ELSE set_log.target_reps END, " +
            "target_duration_sec = CASE WHEN set_log.done = 0 AND excluded.done = 1 " +
            "THEN excluded.target_duration_sec ELSE set_log.target_duration_sec END, " +
            "actual_reps = excluded.actual_reps, actual_duration_sec = excluded.actual_duration_sec, " +
            "done = excluded.done, skip_reason = excluded.skip_reason, rir = excluded.rir, " +
            "is_rir_reference = excluded.is_rir_reference, technique_ok = excluded.technique_ok, " +
            "load_g = excluded.load_g, support_height_cm = excluded.support_height_cm, " +
            "band_label = excluded.band_label, updated_at = excluded.updated_at",
    )
    suspend fun upsertSetLogRow(
        planItemId: Long,
        sessionId: Long,
        setIndex: Int,
        targetReps: Int?,
        targetDurationSec: Int?,
        actualReps: Int?,
        actualDurationSec: Int?,
        done: Boolean,
        skipReason: SkipReason?,
        rir: Int?,
        isRirReference: Boolean,
        techniqueOk: Boolean?,
        loadG: Int?,
        supportHeightCm: Int?,
        bandLabel: String?,
        loggedAt: Instant,
        updatedAt: Instant,
    )

    /** Upsert iz entiteta (vidi [upsertSetLogRow]); `id` se ignoriše. */
    suspend fun upsertSetLog(entity: SetLogEntity) =
        upsertSetLogRow(
            planItemId = entity.planItemId,
            sessionId = entity.sessionId,
            setIndex = entity.setIndex,
            targetReps = entity.targetReps,
            targetDurationSec = entity.targetDurationSec,
            actualReps = entity.actualReps,
            actualDurationSec = entity.actualDurationSec,
            done = entity.done,
            skipReason = entity.skipReason,
            rir = entity.rir,
            isRirReference = entity.isRirReference,
            techniqueOk = entity.techniqueOk,
            loadG = entity.loadG,
            supportHeightCm = entity.supportHeightCm,
            bandLabel = entity.bandLabel,
            loggedAt = entity.loggedAt,
            updatedAt = entity.updatedAt,
        )

    @Query("SELECT * FROM set_log WHERE plan_item_id = :planItemId AND set_index = :setIndex")
    suspend fun setLog(
        planItemId: Long,
        setIndex: Int,
    ): SetLogEntity?

    @Query("SELECT * FROM set_log WHERE plan_item_id = :planItemId ORDER BY set_index")
    suspend fun setLogsOfItem(planItemId: Long): List<SetLogEntity>

    @Query("SELECT * FROM set_log WHERE session_id = :sessionId ORDER BY plan_item_id, set_index")
    suspend fun setLogsOfSession(sessionId: Long): List<SetLogEntity>

    // --- izmene doze (plan_adjustment) ---

    @Insert
    suspend fun insertPlanAdjustments(entities: List<PlanAdjustmentEntity>): List<Long>

    @Query("SELECT * FROM plan_adjustment WHERE session_id = :sessionId ORDER BY id")
    suspend fun adjustmentsOfSession(sessionId: Long): List<PlanAdjustmentEntity>

    @Query("SELECT * FROM plan_adjustment WHERE plan_version_id = :planVersionId ORDER BY id")
    suspend fun adjustmentsOfVersion(planVersionId: Long): List<PlanAdjustmentEntity>

    /**
     * Izmene jednog dana: one koje ciljaju sam dan, njegove blokove ili stavke, i (za snapshot) izmene na nivou
     * sesije kojoj dan pripada.
     */
    @Query(
        "SELECT a.* FROM plan_adjustment a " +
            "LEFT JOIN plan_block ab ON ab.id = a.plan_block_id " +
            "LEFT JOIN plan_item ai ON ai.id = a.plan_item_id " +
            "LEFT JOIN plan_block aib ON aib.id = ai.plan_block_id " +
            "WHERE a.plan_day_id = :planDayId OR ab.plan_day_id = :planDayId OR aib.plan_day_id = :planDayId " +
            "OR a.session_id = (SELECT d.session_id FROM plan_day d WHERE d.id = :planDayId) " +
            "ORDER BY a.id",
    )
    suspend fun adjustmentsOfDay(planDayId: Long): List<PlanAdjustmentEntity>

    @Query("DELETE FROM plan_adjustment WHERE session_id = :sessionId")
    suspend fun deleteAdjustmentsOfSession(sessionId: Long): Int

    // --- check-in ---

    @Update
    suspend fun updateReadinessLog(entity: ReadinessLogEntity): Int

    @Query("SELECT * FROM readiness_log WHERE local_date = :date")
    suspend fun readinessOn(date: LocalDate): ReadinessLogEntity?

    /**
     * Check-in je jedan po danu: ispravka menja isti red (`id` i `created_at` ostaju). Vraća id reda. Pozivalac
     * (komanda) odbija ispravku kad je sesija već započeta.
     */
    @Transaction
    suspend fun upsertReadinessLog(entity: ReadinessLogEntity): Long {
        val existing = readinessOn(entity.localDate) ?: return insertReadinessLog(entity)
        updateReadinessLog(entity.copy(id = existing.id, createdAt = existing.createdAt))
        return existing.id
    }

    // --- rehab / prehab ---

    @Update
    suspend fun updateRehabLog(entity: RehabLogEntity): Int

    @Query("SELECT * FROM rehab_log WHERE local_date = :date ORDER BY kind")
    suspend fun rehabLogsOn(date: LocalDate): List<RehabLogEntity>

    @Query("SELECT * FROM rehab_log WHERE local_date = :date AND kind = :kind")
    suspend fun rehabLog(
        date: LocalDate,
        kind: RehabKind,
    ): RehabLogEntity?

    /** Jedan red po `(local_date, kind)`; ispravka menja isti red. Vraća id reda. */
    @Transaction
    suspend fun upsertRehabLog(entity: RehabLogEntity): Long {
        val existing = rehabLog(entity.localDate, entity.kind) ?: return insertRehabLog(entity)
        updateRehabLog(entity.copy(id = existing.id, createdAt = existing.createdAt))
        return existing.id
    }

    // --- prelaz stanja sesije (T054) ---

    /**
     * Uslovni upis prelaza sesije (`WHERE version = :expectedVersion`), za `TransitionRunner`: 0 redova znači da se
     * stanje u međuvremenu promenilo. `ended_at` i `end_reason` se postavljaju samo pri zatvaranju sesije, a
     * `skip_reason` samo pri preskakanju; ostala polja ostaju kakva jesu.
     */
    @Query(
        "UPDATE session SET status = :status, ended_at = COALESCE(:endedAt, ended_at), " +
            "end_reason = COALESCE(:endReason, end_reason), skip_reason = COALESCE(:skipReason, skip_reason), " +
            "updated_at = :now, version = version + 1 WHERE id = :id AND version = :expectedVersion",
    )
    suspend fun transitionSession(
        id: Long,
        expectedVersion: Int,
        status: SessionStatus,
        endedAt: Instant?,
        endReason: SessionEndReason?,
        skipReason: SkipReason?,
        now: Instant,
    ): Int

    // --- potvrda revizije plana (T059, DB 5.4 korak 7) ---

    /** Sesije ciklusa na datumima od [from] (uključivo), po datumu. */
    @Query("SELECT * FROM session WHERE cycle_id = :cycleId AND local_date >= :from ORDER BY local_date")
    suspend fun sessionsFrom(
        cycleId: Long,
        from: LocalDate,
    ): List<SessionEntity>

    /**
     * Neodrađena sesija (`planned`/`ready`/`adjusted`) se vraća na `planned` i pokazuje na nov važeći dan; snapshot
     * se briše posebno ([deleteSnapshot]). Check-in ostaje (`readiness_log_id`), a ocena spremnosti se računa
     * ponovo pri otvaranju. Vraća 0 kad je `version` zastareo ili je sesija u međuvremenu započeta.
     */
    @Query(
        "UPDATE session SET plan_day_id = :planDayId, status = 'planned', readiness_status = NULL, " +
            "readiness_reasons_json = '[]', engine_version = NULL, rule_config_id = NULL, updated_at = :now, " +
            "version = version + 1 WHERE id = :id AND version = :expectedVersion " +
            "AND status IN ('planned','ready','adjusted')",
    )
    suspend fun resetOpenSession(
        id: Long,
        expectedVersion: Int,
        planDayId: Long,
        now: Instant,
    ): Int

    /** Sve sesije ciklusa po datumu (istorija, T065). */
    @Query("SELECT * FROM session WHERE cycle_id = :cycleId ORDER BY local_date")
    suspend fun sessionsOfCycle(cycleId: Long): List<SessionEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM session WHERE cycle_id = :cycleId AND status = 'in_progress')")
    suspend fun hasSessionInProgress(cycleId: Long): Boolean

    // --- check-in i snapshot (T071, DB 5.2) ---

    /** Check-in-ovi u opsegu datuma (uključivo), po datumu. */
    @Query("SELECT * FROM readiness_log WHERE local_date BETWEEN :from AND :to ORDER BY local_date")
    suspend fun readinessBetween(
        from: LocalDate,
        to: LocalDate,
    ): List<ReadinessLogEntity>

    /** Bol upisan u check-in-u (`pre_treninga`) u opsegu datuma, po datumu. */
    @Query(
        "SELECT * FROM pain_log WHERE moment = 'pre_treninga' AND reference_date BETWEEN :from AND :to " +
            "ORDER BY reference_date, region, location",
    )
    suspend fun preTrainingPainBetween(
        from: LocalDate,
        to: LocalDate,
    ): List<PainLogEntity>

    /** Uklanja unos bola iz check-in-a koji u ispravljenom odgovoru više ne postoji. */
    @Query(
        "DELETE FROM pain_log WHERE reference_date = :date AND moment = 'pre_treninga' AND id NOT IN (:keepIds)",
    )
    suspend fun deletePreTrainingPainExcept(
        date: LocalDate,
        keepIds: List<Long>,
    ): Int

    // --- unos posle treninga (T076, PRD F16.1) ---

    /** Bol upisan posle treninga (`posle`) za dan treninga, po regiji. */
    @Query(
        "SELECT * FROM pain_log WHERE moment = 'posle' AND reference_date = :date ORDER BY region, location, side",
    )
    suspend fun postTrainingPainOn(date: LocalDate): List<PainLogEntity>

    /** Uklanja unos bola posle treninga koji u ispravljenom odgovoru više ne postoji. */
    @Query("DELETE FROM pain_log WHERE reference_date = :date AND moment = 'posle' AND id NOT IN (:keepIds)")
    suspend fun deletePostTrainingPainExcept(
        date: LocalDate,
        keepIds: List<Long>,
    ): Int

    /**
     * Upis session RPE i trajanja na završenu sesiju (`completed`/`partial`); `status` se ne menja. Vraća 0 kad
     * sesija nije završena ili je `version` zastareo.
     */
    @Query(
        "UPDATE session SET session_rpe = :rpe, duration_min = :durationMin, updated_at = :now, " +
            "version = version + 1 WHERE id = :id AND version = :expectedVersion " +
            "AND status IN ('completed','partial')",
    )
    suspend fun savePostWorkout(
        id: Long,
        expectedVersion: Int,
        rpe: Int,
        durationMin: Int?,
        now: Instant,
    ): Int

    // --- bezbednosno zaustavljanje (T079, DB 5.5 korak 2) ---

    /**
     * Prekida preostale serije stavke snapshot-a sesije: `cancelled_from_set` = [fromSet] i razlog. Granica se samo
     * pomera ka ranijoj seriji (ponovljen stop ne vraća prekinute serije). Vraća 1 kad je stavka izmenjena.
     */
    @Query(
        "UPDATE plan_item SET cancelled_from_set = :fromSet, cancel_reason_code = :reason " +
            "WHERE id = :itemId AND (cancelled_from_set IS NULL OR cancelled_from_set > :fromSet)",
    )
    suspend fun cancelSnapshotItemFrom(
        itemId: Long,
        fromSet: Int,
        reason: ReasonCode,
    ): Int

    @Query(
        "SELECT * FROM plan_adjustment WHERE session_id = :sessionId AND source = 'safety' " +
            "AND reason_code IN ('safety_stop', 'injury_activated', 'injury_tightened', " +
            "'phase_immediate_regression') " +
            "AND action IN ('reduce_pct', 'reduce_reps', 'extend_rest') ORDER BY id",
    )
    suspend fun safetyDoseAdjustments(sessionId: Long): List<PlanAdjustmentEntity>

    @Query("SELECT * FROM readiness_log WHERE local_date = :date")
    fun observeReadinessOn(date: LocalDate): Flow<ReadinessLogEntity?>
}
