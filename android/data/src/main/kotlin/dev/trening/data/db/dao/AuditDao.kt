package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.db.entity.StateTransitionEntity
import dev.trening.engine.model.AuditEntity
import java.time.LocalDate

/**
 * DAO za DB 3.10 (T030). Obe tabele su append-only (`imm_*`): nema `UPDATE` ni `DELETE`. Komanda u jednoj
 * transakciji prvo pita [stateTransitionByKey]; ako ključ postoji, vraća sačuvan `result_json` bez upisa
 * (DB 1.9, D102). Dodaje se samo na kraj.
 */
@Dao
interface AuditDao {
    @Insert
    suspend fun insertStateTransition(entity: StateTransitionEntity): Long

    /** Vraća -1 ako idempotency ključ već postoji (ponovljena komanda), inače id novog reda. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStateTransitionIfAbsent(entity: StateTransitionEntity): Long

    @Insert
    suspend fun insertAuditLog(entity: AuditLogEntity): Long

    @Insert
    suspend fun insertAuditLogs(entities: List<AuditLogEntity>): List<Long>

    @Query("SELECT * FROM state_transition WHERE idempotency_key = :idempotencyKey")
    suspend fun stateTransitionByKey(idempotencyKey: String): StateTransitionEntity?

    @Query("SELECT * FROM state_transition WHERE id = :id")
    suspend fun stateTransition(id: Long): StateTransitionEntity?

    /** Komande nad jednim entitetom, od najstarije. */
    @Query(
        "SELECT * FROM state_transition WHERE entity_type = :entityType AND entity_id = :entityId " +
            "ORDER BY occurred_at, id",
    )
    suspend fun stateTransitionsFor(
        entityType: AuditEntity,
        entityId: Long,
    ): List<StateTransitionEntity>

    /** Najnovije komande, najnovija prva. */
    @Query("SELECT * FROM state_transition ORDER BY occurred_at DESC, id DESC LIMIT :limit")
    suspend fun recentStateTransitions(limit: Int): List<StateTransitionEntity>

    @Query("SELECT * FROM audit_log WHERE id = :id")
    suspend fun auditLog(id: Long): AuditLogEntity?

    /** Istorija jednog entiteta, od najstarije. */
    @Query(
        "SELECT * FROM audit_log WHERE entity_type = :entityType AND entity_id = :entityId ORDER BY occurred_at, id",
    )
    suspend fun auditLogFor(
        entityType: AuditEntity,
        entityId: Long,
    ): List<AuditLogEntity>

    /** Sve što je napravila jedna komanda. */
    @Query("SELECT * FROM audit_log WHERE state_transition_id = :stateTransitionId ORDER BY id")
    suspend fun auditLogForTransition(stateTransitionId: Long): List<AuditLogEntity>

    @Query("SELECT * FROM audit_log WHERE event = :event ORDER BY occurred_at DESC, id DESC LIMIT :limit")
    suspend fun auditLogByEvent(
        event: String,
        limit: Int,
    ): List<AuditLogEntity>

    @Query(
        "SELECT entity_id FROM audit_log WHERE entity_type = 'accessory_progress' " +
            "AND event = 'accessory_plan_proposed' AND details_json = :planDetails",
    )
    suspend fun accessoryProgressOfPlan(planDetails: String): List<Long>

    /** Audit po lokalnom danu, od najstarijeg. */
    @Query("SELECT * FROM audit_log WHERE local_date BETWEEN :from AND :to ORDER BY occurred_at, id")
    suspend fun auditLogBetween(
        from: LocalDate,
        to: LocalDate,
    ): List<AuditLogEntity>

    @Query("SELECT * FROM audit_log ORDER BY occurred_at DESC, id DESC LIMIT :limit")
    suspend fun recentAuditLog(limit: Int): List<AuditLogEntity>

    @Query("SELECT COUNT(*) FROM audit_log")
    suspend fun auditLogCount(): Long

    @Query(
        "SELECT s.plan_day_id FROM audit_log a JOIN session s ON s.id = a.entity_id " +
            "WHERE a.state_transition_id = :transitionId AND a.entity_type = 'session' AND a.event = :event ORDER BY a.id",
    )
    suspend fun planDaysClosedByCycleAbort(
        transitionId: Long,
        event: String,
    ): List<Long>

    /** Poslednja prijava koja je promenila ograničenja lakta (T079). */
    @Query(
        "SELECT t.* FROM state_transition t JOIN audit_log a ON a.state_transition_id = t.id " +
            "WHERE t.command = :command AND a.event IN ('injury_activated', 'injury_tightened') " +
            "ORDER BY t.id DESC LIMIT 1",
    )
    suspend fun latestInjuryChange(command: String): StateTransitionEntity?
}
