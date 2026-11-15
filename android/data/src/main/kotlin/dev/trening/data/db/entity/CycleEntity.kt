package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

// T031 (DB 3.3): skelet. Tiket T031 dodaje sve kolone, enum konvertere i triggere u MacrocycleConstraints.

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
    @ColumnInfo(name = "plan_marker", defaultValue = "1") val planMarker: Int? = 1,
    @ColumnInfo(name = "active_marker") val activeMarker: Int? = null,
    @ColumnInfo(name = "initial_battery_id") val initialBatteryId: Long? = null,
    @ColumnInfo(name = "retest_battery_id") val retestBatteryId: Long? = null,
    @ColumnInfo(name = "current_plan_version_id") val currentPlanVersionId: Long? = null,
    @ColumnInfo(name = "previous_cycle_id") val previousCycleId: Long? = null,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)
