package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

// T031 (DB 3.2): skelet. Tiket T031 dodaje sve kolone, enum konvertere i triggere u MacrocycleConstraints.

/** Makrociklus; jedan aktivan (`active_marker`). Ciklična veza ka reviziji je nullable (DB 1.7). */
@Entity(
    tableName = "macrocycle",
    foreignKeys = [
        ForeignKey(
            entity = MacrocycleRevisionEntity::class,
            parentColumns = ["id"],
            childColumns = ["current_revision_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = MacrocycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["previous_macrocycle_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["active_marker"], unique = true),
        Index(value = ["current_revision_id"]),
        Index(value = ["previous_macrocycle_id"]),
    ],
)
data class MacrocycleEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "current_revision_id") val currentRevisionId: Long? = null,
    @ColumnInfo(name = "previous_macrocycle_id") val previousMacrocycleId: Long? = null,
    @ColumnInfo(name = "active_marker", defaultValue = "1") val activeMarker: Int? = 1,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)

/** Revizija makrociklusa; jedna otvorena (`open_marker`); briše se kaskadno samo uz nacrt. */
@Entity(
    tableName = "macrocycle_revision",
    foreignKeys = [
        ForeignKey(
            entity = MacrocycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["macrocycle_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = RuleConfigEntity::class,
            parentColumns = ["id"],
            childColumns = ["rule_config_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["macrocycle_id", "revision_no"], unique = true),
        Index(value = ["macrocycle_id", "open_marker"], unique = true),
        Index(value = ["rule_config_id"]),
    ],
)
data class MacrocycleRevisionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "macrocycle_id") val macrocycleId: Long,
    @ColumnInfo(name = "revision_no") val revisionNo: Int,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long,
    @ColumnInfo(name = "open_marker", defaultValue = "1") val openMarker: Int? = 1,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)
