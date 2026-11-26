package dev.trening.data.db.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import androidx.room.Transaction
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.db.entity.ToleratedReferenceEntity
import dev.trening.data.db.entity.TrainingMaxRevisionEntity
import dev.trening.data.db.relation.PlanDayWithBlocks
import java.time.LocalDate

/** Zaključan test zapis sa datumom dana testa i intervalom beep bloka (ako je blok sačuvan). */
data class ObservationRow(
    @Embedded val observation: TestObservationEntity,
    /** Dan sesije testa, a bez sesije početak baterije. */
    @ColumnInfo(name = "result_date") val date: LocalDate,
    @ColumnInfo(name = "block_interval_sec") val blockIntervalSec: Int?,
)

/** Urađena serija pomoćne vežbe (`role = accessory`) sa uslovima izvođenja i datumom sesije. */
data class AccessorySetRow(
    @ColumnInfo(name = "session_date") val date: LocalDate,
    @ColumnInfo(name = "exercise_code") val exerciseCode: String,
    @ColumnInfo(name = "variant_code") val variantCode: String,
    @ColumnInfo(name = "band_label") val bandLabel: String?,
    @ColumnInfo(name = "support_height_cm") val supportHeightCm: Int?,
    @ColumnInfo(name = "load_g") val loadG: Int?,
    @ColumnInfo(name = "reps") val reps: Int?,
    @ColumnInfo(name = "duration_sec") val durationSec: Int?,
    @ColumnInfo(name = "rir") val rir: Int?,
)

/**
 * T066 (PRD F22, DB 5.x): upiti za ekran Napredak. Samo čitanje; sve što se prikazuje stiže iz sačuvanih
 * zapisa u jednoj transakciji (`ProgressReader`). Dodaje se samo na kraj (README 5).
 */
@Dao
interface ProgressDao {
    /** Samo zaključane baterije: zapis posle zaključavanja je neizmenjiv (DB 3.4). */
    @Query(
        "SELECT o.*, COALESCE(s.local_date, b.start_date) AS result_date, pb.emom_interval_sec AS block_interval_sec " +
            "FROM test_observation o JOIN test_battery b ON b.id = o.battery_id " +
            "LEFT JOIN session s ON s.id = o.session_id LEFT JOIN plan_block pb ON pb.id = o.plan_block_id " +
            "WHERE b.status = 'locked' ORDER BY o.test_code, result_date, o.id",
    )
    suspend fun lockedObservations(): List<ObservationRow>

    @Query("SELECT * FROM training_max_revision WHERE status = 'confirmed' ORDER BY base_code, effective_from, id")
    suspend fun confirmedTrainingMaxes(): List<TrainingMaxRevisionEntity>

    @Query("SELECT * FROM pain_log ORDER BY reference_date, id")
    suspend fun painLogs(): List<PainLogEntity>

    /** Svi redovi, i zamenjeni (`current_marker` NULL): istorija bezbolne doze. */
    @Query("SELECT * FROM tolerated_reference ORDER BY exercise_code, variant_code, observed_on, id")
    suspend fun toleratedReferences(): List<ToleratedReferenceEntity>

    /** Ciklusi koji su počeli ili su predloženi u okviru makrociklusa; odbačeni i nepokrenuti predlozi ne. */
    @Query(
        "SELECT * FROM cycle WHERE status NOT IN ('proposed', 'discarded') " +
            "ORDER BY COALESCE(start_date, planned_start_date), id",
    )
    suspend fun startedCycles(): List<CycleEntity>

    /** Svi ciklusi koji nisu odbačeni (planirane nedelje razvoja po cilju). */
    @Query("SELECT * FROM cycle WHERE status != 'discarded' ORDER BY COALESCE(start_date, planned_start_date), id")
    suspend fun nonDiscardedCycles(): List<CycleEntity>

    @Transaction
    @Query("SELECT * FROM plan_day WHERE plan_version_id = :versionId AND layer = 'plan' ORDER BY date")
    suspend fun dayTreesOfVersion(versionId: Long): List<PlanDayWithBlocks>

    @Transaction
    @Query(
        "SELECT * FROM plan_day WHERE cycle_id = :cycleId AND layer = 'plan' AND current_marker = 1 ORDER BY date",
    )
    suspend fun currentDayTrees(cycleId: Long): List<PlanDayWithBlocks>

    /** Snapshot-ovi sesija ciklusa (`layer = session`), svaki sa svojim blokovima i stavkama. */
    @Transaction
    @Query("SELECT * FROM plan_day WHERE cycle_id = :cycleId AND layer = 'session' ORDER BY date")
    suspend fun snapshotTrees(cycleId: Long): List<PlanDayWithBlocks>

    @Query("SELECT * FROM session WHERE cycle_id = :cycleId ORDER BY local_date")
    suspend fun sessionsOfCycle(cycleId: Long): List<SessionEntity>

    @Query(
        "SELECT l.* FROM set_log l JOIN session s ON s.id = l.session_id WHERE s.cycle_id = :cycleId " +
            "ORDER BY l.session_id, l.plan_item_id, l.set_index",
    )
    suspend fun setLogsOfCycle(cycleId: Long): List<SetLogEntity>

    @Query(
        "SELECT s.local_date AS session_date, i.exercise_code AS exercise_code, i.variant_code AS variant_code, " +
            "COALESCE(l.band_label, i.band_label) AS band_label, " +
            "COALESCE(l.support_height_cm, i.support_height_cm) AS support_height_cm, " +
            "COALESCE(l.load_g, i.load_g) AS load_g, COALESCE(l.actual_reps, l.target_reps) AS reps, " +
            "COALESCE(l.actual_duration_sec, l.target_duration_sec) AS duration_sec, l.rir AS rir " +
            "FROM set_log l JOIN plan_item i ON i.id = l.plan_item_id JOIN session s ON s.id = l.session_id " +
            "WHERE l.done = 1 AND i.role = 'accessory' " +
            "AND (:cycleId IS NULL OR s.cycle_id = :cycleId) AND (:through IS NULL OR s.local_date <= :through) " +
            "ORDER BY s.local_date, l.session_id, l.plan_item_id, l.set_index",
    )
    suspend fun accessorySets(
        cycleId: Long? = null,
        through: LocalDate? = null,
    ): List<AccessorySetRow>
}
