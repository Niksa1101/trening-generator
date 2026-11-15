package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// T033 (DB 3.8): skelet. Tiket T033 dodaje sve kolone, enum konvertere i triggere u InjuryConstraints.

/** Deload, taper, bridge, pauza (F18); jedna otvorena po ciklusu (`open_marker`). */
@Entity(
    tableName = "recovery_phase",
    foreignKeys = [
        ForeignKey(
            entity = CycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycle_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = RecoveryPhaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["merged_into_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = PlanVersionEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_version_id"],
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
        Index(value = ["cycle_id", "open_marker"], unique = true),
        Index(value = ["merged_into_id"]),
        Index(value = ["plan_version_id"]),
        Index(value = ["rule_config_id"]),
    ],
)
data class RecoveryPhaseEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "cycle_id") val cycleId: Long,
    @ColumnInfo(name = "merged_into_id") val mergedIntoId: Long? = null,
    @ColumnInfo(name = "plan_version_id") val planVersionId: Long? = null,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long,
    @ColumnInfo(name = "open_marker") val openMarker: Int? = null,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)
