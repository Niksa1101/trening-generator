package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate

// T032 (DB 3.6): skelet. Tiket T032 dodaje sve kolone, enum konvertere i triggere u PlanConstraints.

/** Jedan trening (ili test) dan; unique `local_date`. */
@Entity(
    tableName = "session",
    foreignKeys = [
        ForeignKey(
            entity = CycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycle_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = PlanDayEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_day_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = ReadinessLogEntity::class,
            parentColumns = ["id"],
            childColumns = ["readiness_log_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = RuleConfigEntity::class,
            parentColumns = ["id"],
            childColumns = ["rule_config_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["local_date"], unique = true),
        Index(value = ["cycle_id", "local_date"]),
        Index(value = ["plan_day_id"]),
        Index(value = ["readiness_log_id"]),
        Index(value = ["rule_config_id"]),
    ],
)
data class SessionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "cycle_id") val cycleId: Long,
    @ColumnInfo(name = "local_date") val localDate: LocalDate,
    @ColumnInfo(name = "plan_day_id") val planDayId: Long,
    @ColumnInfo(name = "readiness_log_id") val readinessLogId: Long? = null,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long? = null,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)

/** Ostvarena serija; pokazuje samo na stavke `session` sloja (RESTRICT, upsert po `(plan_item_id, set_index)`). */
@Entity(
    tableName = "set_log",
    foreignKeys = [
        ForeignKey(
            entity = PlanItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_item_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["plan_item_id", "set_index"], unique = true),
        Index(value = ["session_id"]),
    ],
)
data class SetLogEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "plan_item_id") val planItemId: Long,
    @ColumnInfo(name = "session_id") val sessionId: Long,
    @ColumnInfo(name = "set_index") val setIndex: Int,
    @ColumnInfo(name = "logged_at") val loggedAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
)

/** Vidljiva izmena doze sa razlogom; kaskada uz session snapshot ili reviziju plana. */
@Entity(
    tableName = "plan_adjustment",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = PlanVersionEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_version_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = PlanDayEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_day_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = PlanBlockEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_block_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = PlanItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["session_id"]),
        Index(value = ["plan_version_id"]),
        Index(value = ["plan_day_id"]),
        Index(value = ["plan_block_id"]),
        Index(value = ["plan_item_id"]),
    ],
)
data class PlanAdjustmentEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: Long? = null,
    @ColumnInfo(name = "plan_version_id") val planVersionId: Long? = null,
    @ColumnInfo(name = "plan_day_id") val planDayId: Long? = null,
    @ColumnInfo(name = "plan_block_id") val planBlockId: Long? = null,
    @ColumnInfo(name = "plan_item_id") val planItemId: Long? = null,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)

/** Dnevni check-in; unique `local_date` (jedan po danu). */
@Entity(
    tableName = "readiness_log",
    foreignKeys = [
        ForeignKey(
            entity = RuleConfigEntity::class,
            parentColumns = ["id"],
            childColumns = ["rule_config_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["local_date"], unique = true),
        Index(value = ["rule_config_id"]),
    ],
)
data class ReadinessLogEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "local_date") val localDate: LocalDate,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
)

/** Tekstualni rehab/prehab; unique `(local_date, kind)`. */
@Entity(
    tableName = "rehab_log",
    indices = [Index(value = ["local_date", "kind"], unique = true)],
)
data class RehabLogEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "local_date") val localDate: LocalDate,
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)
