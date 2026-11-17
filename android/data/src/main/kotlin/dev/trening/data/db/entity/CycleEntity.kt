package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.TemplateId
import java.time.Instant
import java.time.LocalDate

// T031 (DB 3.3): sve kolone; provere su u `MacrocycleConstraints`, enum konverteri u `MacrocycleConverters`.
// Markeri se izvode iz statusa (`EntityMarkers.activeCycle` / `planCycle`).

/**
 * Ciklus (challenge). `active_marker` = jedan aktivan, `plan_marker` = jedan neodbačen po rednom broju.
 * Ciklične reference (`initial_battery_id`, `current_plan_version_id`) su nullable (DB 1.7).
 */
@Entity(
    tableName = "cycle",
    foreignKeys = [
        ForeignKey(
            entity = MacrocycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["macrocycle_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = MacrocycleRevisionEntity::class,
            parentColumns = ["id"],
            childColumns = ["macrocycle_revision_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = TestBatteryEntity::class,
            parentColumns = ["id"],
            childColumns = ["initial_battery_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = TestBatteryEntity::class,
            parentColumns = ["id"],
            childColumns = ["retest_battery_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = PlanVersionEntity::class,
            parentColumns = ["id"],
            childColumns = ["current_plan_version_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = CycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["previous_cycle_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["macrocycle_id", "sequence_no", "plan_marker"], unique = true),
        Index(value = ["active_marker"], unique = true),
        Index(value = ["status"]),
        Index(value = ["macrocycle_revision_id"]),
        Index(value = ["initial_battery_id"]),
        Index(value = ["retest_battery_id"]),
        Index(value = ["current_plan_version_id"]),
        Index(value = ["previous_cycle_id"]),
    ],
)
data class CycleEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "macrocycle_id") val macrocycleId: Long,
    @ColumnInfo(name = "macrocycle_revision_id") val macrocycleRevisionId: Long,
    @ColumnInfo(name = "sequence_no") val sequenceNo: Int,
    @ColumnInfo(name = "goal") val goal: Goal,
    @ColumnInfo(name = "template_id") val templateId: TemplateId,
    /** Registar engine-a, npr. `zimski_maxxing_v2`. */
    @ColumnInfo(name = "template_version") val templateVersion: String,
    @ColumnInfo(name = "status", defaultValue = "'proposed'") val status: CycleStatus = CycleStatus.PROPOSED,
    @ColumnInfo(name = "development_weeks") val developmentWeeks: Int,
    /** Indeks šablona; čuva se tokom `bridge`/`paused` (F21.2). */
    @ColumnInfo(name = "template_week_cursor") val templateWeekCursor: Int? = null,
    @ColumnInfo(name = "planned_start_date") val plannedStartDate: LocalDate,
    @ColumnInfo(name = "planned_end_date") val plannedEndDate: LocalDate,
    @ColumnInfo(name = "start_date") val startDate: LocalDate? = null,
    @ColumnInfo(name = "end_date") val endDate: LocalDate? = null,
    /** Kopija rasporeda pri aktivaciji (JSON). */
    @ColumnInfo(name = "schedule_snapshot_json") val scheduleSnapshotJson: String? = null,
    @ColumnInfo(name = "plan_marker", defaultValue = "1") val planMarker: Int? = EntityMarkers.ONE,
    @ColumnInfo(name = "active_marker") val activeMarker: Int? = null,
    @ColumnInfo(name = "initial_battery_id") val initialBatteryId: Long? = null,
    @ColumnInfo(name = "retest_battery_id") val retestBatteryId: Long? = null,
    @ColumnInfo(name = "current_plan_version_id") val currentPlanVersionId: Long? = null,
    @ColumnInfo(name = "previous_cycle_id") val previousCycleId: Long? = null,
    /** Verzija engine-a pri baseline-u. */
    @ColumnInfo(name = "engine_version") val engineVersion: String? = null,
    /** Evaluacija ciklusa (isti protokoli pre/posle, ostvarenost, oporavak, specijalizacija; JSON). */
    @ColumnInfo(name = "evaluation_json") val evaluationJson: String? = null,
    @ColumnInfo(name = "evaluated_at") val evaluatedAt: Instant? = null,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "activated_at") val activatedAt: Instant? = null,
    @ColumnInfo(name = "completed_at") val completedAt: Instant? = null,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)
