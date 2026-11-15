package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

// T031 (DB 3.4): skelet. Tiket T031 dodaje sve kolone, enum konvertere i triggere u MacrocycleConstraints.

/** Jedna test (ili retest) nedelja. Retest ciklusa N je početna baterija ciklusa N+1 (bez kopije). */
@Entity(
    tableName = "test_battery",
    foreignKeys = [
        ForeignKey(
            entity = CycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycle_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index(value = ["cycle_id"])],
)
data class TestBatteryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "cycle_id") val cycleId: Long,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)

/** Neizmenjiv test zapis (posle zaključavanja baterije). */
@Entity(
    tableName = "test_observation",
    foreignKeys = [
        ForeignKey(
            entity = TestBatteryEntity::class,
            parentColumns = ["id"],
            childColumns = ["battery_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = PlanBlockEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_block_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = TestObservationEntity::class,
            parentColumns = ["id"],
            childColumns = ["reference_observation_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["battery_id", "test_code"], unique = true),
        Index(value = ["session_id"]),
        Index(value = ["plan_block_id"]),
        Index(value = ["reference_observation_id"]),
    ],
)
data class TestObservationEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "battery_id") val batteryId: Long,
    @ColumnInfo(name = "session_id") val sessionId: Long? = null,
    @ColumnInfo(name = "plan_block_id") val planBlockId: Long? = null,
    @ColumnInfo(name = "reference_observation_id") val referenceObservationId: Long? = null,
    @ColumnInfo(name = "test_code") val testCode: String,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
)

/** Konzervativna, verzionisana baza za plan; jedan otvoren predlog po bazi (`open_marker`). */
@Entity(
    tableName = "training_max_revision",
    foreignKeys = [
        ForeignKey(
            entity = TestObservationEntity::class,
            parentColumns = ["id"],
            childColumns = ["source_observation_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = TrainingMaxRevisionEntity::class,
            parentColumns = ["id"],
            childColumns = ["previous_revision_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = CycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycle_id"],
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
        Index(value = ["base_code", "open_marker"], unique = true),
        Index(value = ["source_observation_id"]),
        Index(value = ["previous_revision_id"]),
        Index(value = ["cycle_id"]),
        Index(value = ["rule_config_id"]),
    ],
)
data class TrainingMaxRevisionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "base_code") val baseCode: String,
    @ColumnInfo(name = "source_observation_id") val sourceObservationId: Long? = null,
    @ColumnInfo(name = "previous_revision_id") val previousRevisionId: Long? = null,
    @ColumnInfo(name = "cycle_id") val cycleId: Long? = null,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long,
    @ColumnInfo(name = "open_marker", defaultValue = "1") val openMarker: Int? = 1,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)
