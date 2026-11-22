package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.MacrocycleStatus
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

/**
 * DAO za DB 3.2 (makrociklus i njegove revizije). Dodaje se samo na kraj (README 5).
 *
 * Izmene stanja su optimistične (DB 1.9): `UPDATE ... WHERE id = :id AND version = :version` vraća broj
 * izmenjenih redova, 0 znači `stale`. Marker kolone se prosleđuju izračunate iz statusa (`EntityMarkers`).
 */
@Dao
interface MacrocycleDao {
    @Insert
    suspend fun insertMacrocycle(entity: MacrocycleEntity): Long

    @Insert
    suspend fun insertMacrocycleRevision(entity: MacrocycleRevisionEntity): Long

    @Query("SELECT * FROM macrocycle WHERE id = :id")
    suspend fun macrocycle(id: Long): MacrocycleEntity?

    /** Jedini aktivan makrociklus (`draft`, `active` ili `review`), ako postoji. */
    @Query("SELECT * FROM macrocycle WHERE active_marker = 1")
    suspend fun activeMacrocycle(): MacrocycleEntity?

    @Query("SELECT * FROM macrocycle WHERE active_marker = 1")
    fun observeActiveMacrocycle(): Flow<MacrocycleEntity?>

    /** Svi makrociklusi, najnoviji prvi. */
    @Query("SELECT * FROM macrocycle ORDER BY id DESC")
    suspend fun allMacrocycles(): List<MacrocycleEntity>

    @Query("SELECT * FROM macrocycle_revision WHERE id = :id")
    suspend fun macrocycleRevision(id: Long): MacrocycleRevisionEntity?

    /** Važeća revizija makrociklusa (`macrocycle.current_revision_id`). */
    @Query(
        "SELECT r.* FROM macrocycle_revision r JOIN macrocycle m ON m.current_revision_id = r.id " +
            "WHERE m.id = :macrocycleId",
    )
    suspend fun currentRevision(macrocycleId: Long): MacrocycleRevisionEntity?

    @Query(
        "SELECT r.* FROM macrocycle_revision r JOIN macrocycle m ON m.current_revision_id = r.id " +
            "WHERE m.active_marker = 1",
    )
    fun observeActiveCurrentRevision(): Flow<MacrocycleRevisionEntity?>

    /** Otvoren predlog revizije (`open_marker = 1`, status `proposed`), ako postoji. */
    @Query("SELECT * FROM macrocycle_revision WHERE macrocycle_id = :macrocycleId AND open_marker = 1")
    suspend fun openRevision(macrocycleId: Long): MacrocycleRevisionEntity?

    @Query("SELECT * FROM macrocycle_revision WHERE macrocycle_id = :macrocycleId ORDER BY revision_no")
    suspend fun revisionsOf(macrocycleId: Long): List<MacrocycleRevisionEntity>

    @Query("SELECT COALESCE(MAX(revision_no), 0) + 1 FROM macrocycle_revision WHERE macrocycle_id = :macrocycleId")
    suspend fun nextRevisionNo(macrocycleId: Long): Int

    /**
     * Prelaz stanja makrociklusa (DB 5.9). Prazni (`null`) datumi i trenuci ostavljaju postojeću vrednost.
     * Vraća 0 kad je `version` zastareo.
     */
    @Query(
        "UPDATE macrocycle SET status = :status, active_marker = :activeMarker, " +
            "planned_end_date = COALESCE(:plannedEndDate, planned_end_date), " +
            "actual_end_date = COALESCE(:actualEndDate, actual_end_date), " +
            "activated_at = COALESCE(:activatedAt, activated_at), " +
            "completed_at = COALESCE(:completedAt, completed_at), version = version + 1 " +
            "WHERE id = :id AND version = :version",
    )
    suspend fun updateMacrocycleState(
        id: Long,
        version: Int,
        status: MacrocycleStatus,
        activeMarker: Int?,
        plannedEndDate: LocalDate? = null,
        actualEndDate: LocalDate? = null,
        activatedAt: Instant? = null,
        completedAt: Instant? = null,
    ): Int

    /** Potvrda revizije: makrociklus pokazuje na novu važeću reviziju i njen planirani kraj. */
    @Query(
        "UPDATE macrocycle SET current_revision_id = :revisionId, planned_end_date = :plannedEndDate, " +
            "version = version + 1 WHERE id = :id AND version = :version",
    )
    suspend fun setCurrentRevision(
        id: Long,
        version: Int,
        revisionId: Long,
        plannedEndDate: LocalDate,
    ): Int

    /**
     * Odluka o predlogu revizije (`confirmed`, `rejected`, `expired`, `obsolete`): status, marker i trenutak
     * odluke u jednom upisu. Potvrđenu reviziju trigger više ne dozvoljava da se menja.
     */
    @Query(
        "UPDATE macrocycle_revision SET status = :status, open_marker = :openMarker, decided_at = :decidedAt, " +
            "version = version + 1 WHERE id = :id AND version = :version",
    )
    suspend fun decideRevision(
        id: Long,
        version: Int,
        status: DecisionStatus,
        openMarker: Int?,
        decidedAt: Instant,
    ): Int

    /** Posledica revizije plana ciklusa (DB 5.4 korak 8): novi planirani kraj makrociklusa; 0 = `stale`. */
    @Query(
        "UPDATE macrocycle SET planned_end_date = :plannedEndDate, version = version + 1 " +
            "WHERE id = :id AND version = :version",
    )
    suspend fun shiftPlannedEnd(
        id: Long,
        version: Int,
        plannedEndDate: LocalDate,
    ): Int
}
