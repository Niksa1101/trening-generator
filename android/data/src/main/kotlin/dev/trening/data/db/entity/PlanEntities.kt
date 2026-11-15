package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate

// T032 (DB 3.5): skelet. Tiket T032 dodaje sve kolone, enum konvertere i triggere u PlanConstraints.
// Kompozicija plana: plan_version -> plan_week -> plan_day -> plan_block -> plan_item (CASCADE, DB 1.7).

/** Baseline (revizija 1) ili revizija plana ciklusa; jedan otvoren predlog po ciklusu (`open_marker`). */
@Entity(
    tableName = "plan_version",
    foreignKeys = [
        ForeignKey(
            entity = CycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycle_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = PlanVersionEntity::class,
            parentColumns = ["id"],
            childColumns = ["parent_version_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = RuleConfigEntity::class,
            parentColumns = ["id"],
            childColumns = ["rule_config_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["cycle_id", "revision_no"], unique = true),
        Index(value = ["cycle_id", "open_marker"], unique = true),
        Index(value = ["parent_version_id"]),
        Index(value = ["rule_config_id"]),
    ],
)
data class PlanVersionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "cycle_id") val cycleId: Long,
    @ColumnInfo(name = "revision_no") val revisionNo: Int,
    @ColumnInfo(name = "parent_version_id") val parentVersionId: Long? = null,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long,
    @ColumnInfo(name = "open_marker", defaultValue = "1") val openMarker: Int? = 1,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)

/** Koje TM revizije je revizija plana koristila (F19, AT21). */
@Entity(
    tableName = "plan_version_training_max",
    primaryKeys = ["plan_version_id", "base_code"],
    foreignKeys = [
        ForeignKey(
            entity = PlanVersionEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_version_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TrainingMaxRevisionEntity::class,
            parentColumns = ["id"],
            childColumns = ["training_max_revision_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index(value = ["training_max_revision_id"])],
)
data class PlanVersionTrainingMaxEntity(
    @ColumnInfo(name = "plan_version_id") val planVersionId: Long,
    @ColumnInfo(name = "base_code") val baseCode: String,
    @ColumnInfo(name = "training_max_revision_id") val trainingMaxRevisionId: Long,
)

/** Nedelja plana. */
@Entity(
    tableName = "plan_week",
    foreignKeys = [
        ForeignKey(
            entity = PlanVersionEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_version_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycle_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = RecoveryPhaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["recovery_phase_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["plan_version_id", "week_index"], unique = true),
        Index(value = ["cycle_id", "week_index"]),
        Index(value = ["recovery_phase_id"]),
    ],
)
data class PlanWeekEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "plan_version_id") val planVersionId: Long,
    @ColumnInfo(name = "cycle_id") val cycleId: Long,
    @ColumnInfo(name = "week_index") val weekIndex: Int,
    @ColumnInfo(name = "recovery_phase_id") val recoveryPhaseId: Long? = null,
)

/** Dan plana: sloj `plan` (važeći) ili `session` (snapshot sesije, kopija istih tabela, D91). */
@Entity(
    tableName = "plan_day",
    foreignKeys = [
        ForeignKey(
            entity = CycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycle_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = PlanVersionEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_version_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = PlanWeekEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_week_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = PlanDayEntity::class,
            parentColumns = ["id"],
            childColumns = ["source_plan_day_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = PlanVersionEntity::class,
            parentColumns = ["id"],
            childColumns = ["superseded_by_version_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["cycle_id", "date", "current_marker"], unique = true),
        Index(value = ["session_id"], unique = true),
        Index(value = ["plan_version_id"]),
        Index(value = ["plan_week_id"]),
        Index(value = ["source_plan_day_id"]),
        Index(value = ["superseded_by_version_id"]),
    ],
)
data class PlanDayEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "cycle_id") val cycleId: Long,
    @ColumnInfo(name = "plan_version_id") val planVersionId: Long,
    @ColumnInfo(name = "plan_week_id") val planWeekId: Long,
    @ColumnInfo(name = "session_id") val sessionId: Long? = null,
    @ColumnInfo(name = "source_plan_day_id") val sourcePlanDayId: Long? = null,
    @ColumnInfo(name = "date") val date: LocalDate,
    @ColumnInfo(name = "current_marker") val currentMarker: Int? = null,
    @ColumnInfo(name = "superseded_by_version_id") val supersededByVersionId: Long? = null,
)

/** Blok dana. */
@Entity(
    tableName = "plan_block",
    foreignKeys = [
        ForeignKey(
            entity = PlanDayEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_day_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = PlanBlockEntity::class,
            parentColumns = ["id"],
            childColumns = ["source_block_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["plan_day_id", "position"], unique = true),
        Index(value = ["source_block_id"]),
    ],
)
data class PlanBlockEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "plan_day_id") val planDayId: Long,
    @ColumnInfo(name = "position") val position: Int,
    @ColumnInfo(name = "source_block_id") val sourceBlockId: Long? = null,
)

/** Stavka (vežba) bloka. */
@Entity(
    tableName = "plan_item",
    foreignKeys = [
        ForeignKey(
            entity = PlanBlockEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_block_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TrainingMaxRevisionEntity::class,
            parentColumns = ["id"],
            childColumns = ["training_max_revision_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = PlanItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["source_item_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["plan_block_id", "position"], unique = true),
        Index(value = ["training_max_revision_id"]),
        Index(value = ["source_item_id"]),
    ],
)
data class PlanItemEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "plan_block_id") val planBlockId: Long,
    @ColumnInfo(name = "position") val position: Int,
    @ColumnInfo(name = "training_max_revision_id") val trainingMaxRevisionId: Long? = null,
    @ColumnInfo(name = "source_item_id") val sourceItemId: Long? = null,
)
