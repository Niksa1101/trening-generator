package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

// T033 (DB 3.9): skelet. Tiket T033 dodaje sve kolone, enum konvertere i triggere u InjuryConstraints.

/** Prioritet mišićne grupe (F20.1); jedan aktivan po grupi (`active_marker`), istorija ostaje. */
@Entity(
    tableName = "specialization_target",
    indices = [Index(value = ["muscle_group", "active_marker"], unique = true)],
)
data class SpecializationTargetEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "muscle_group") val muscleGroup: String,
    @ColumnInfo(name = "active_marker", defaultValue = "1") val activeMarker: Int? = 1,
    @ColumnInfo(name = "activated_at") val activatedAt: Instant,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)

/** Preskripcija dodatne vežbe i double progression (F20.3); jedan otvoren predlog po vežbi i varijanti. */
@Entity(
    tableName = "accessory_progress",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["source_session_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = AccessoryProgressEntity::class,
            parentColumns = ["id"],
            childColumns = ["previous_revision_id"],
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
        Index(value = ["exercise_code", "variant_code", "open_marker"], unique = true),
        Index(value = ["source_session_id"]),
        Index(value = ["previous_revision_id"]),
        Index(value = ["rule_config_id"]),
    ],
)
data class AccessoryProgressEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "exercise_code") val exerciseCode: String,
    @ColumnInfo(name = "variant_code", defaultValue = "'std'") val variantCode: String = "std",
    @ColumnInfo(name = "source_session_id") val sourceSessionId: Long? = null,
    @ColumnInfo(name = "previous_revision_id") val previousRevisionId: Long? = null,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long,
    @ColumnInfo(name = "open_marker", defaultValue = "1") val openMarker: Int? = 1,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)
