package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate

// T030 (DB 3.1): skelet. Tiket T030 dodaje sve kolone, enum konvertere i `chk_*` triggere u ProfileConstraints.

/** Singleton (id = 1): podaci o instalaciji baze. Upisuje se u `onCreate` (DB 6.3). */
@Entity(tableName = "app_meta")
data class AppMetaEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Long = 1,
    @ColumnInfo(name = "installation_id") val installationId: String,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "created_schema_version") val createdSchemaVersion: Int,
    @ColumnInfo(name = "restored_at") val restoredAt: Instant? = null,
    @ColumnInfo(name = "restored_from_schema_version") val restoredFromSchemaVersion: Int? = null,
    @ColumnInfo(name = "restored_backup_created_at") val restoredBackupCreatedAt: Instant? = null,
)

/** Singleton (id = 1): profil, nastaje na kraju wizarda (F13.3). */
@Entity(tableName = "training_profile")
data class TrainingProfileEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Long = 1,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)

/** Oprema (F13.3, F20.3): jedan red po komadu ili opciji. */
@Entity(tableName = "equipment_item")
data class EquipmentItemEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "added_at") val addedAt: Instant,
)

/** Ograničenja koja korisnik unese (F13.3). */
@Entity(
    tableName = "user_restriction",
    foreignKeys = [
        ForeignKey(
            entity = InjuryStateEntity::class,
            parentColumns = ["id"],
            childColumns = ["injury_state_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index(value = ["injury_state_id"])],
)
data class UserRestrictionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "injury_state_id") val injuryStateId: Long? = null,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)

/** Bezbolna referentna doza; jedan važeći red po vežbi i varijanti (marker, DB 1.6). */
@Entity(
    tableName = "tolerated_reference",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["source_session_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = InjuryStateEntity::class,
            parentColumns = ["id"],
            childColumns = ["injury_state_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["exercise_code", "variant_code", "current_marker"], unique = true),
        Index(value = ["source_session_id"]),
        Index(value = ["injury_state_id"]),
    ],
)
data class ToleratedReferenceEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "exercise_code") val exerciseCode: String,
    @ColumnInfo(name = "variant_code", defaultValue = "'std'") val variantCode: String = "std",
    @ColumnInfo(name = "current_marker", defaultValue = "1") val currentMarker: Int? = 1,
    @ColumnInfo(name = "source_session_id") val sourceSessionId: Long? = null,
    @ColumnInfo(name = "injury_state_id") val injuryStateId: Long? = null,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)

/** Singleton (id = 1): autosave wizarda (F13.1). */
@Entity(
    tableName = "wizard_draft",
    foreignKeys = [
        ForeignKey(
            entity = MacrocycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["macrocycle_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index(value = ["macrocycle_id"])],
)
data class WizardDraftEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Long = 1,
    @ColumnInfo(name = "macrocycle_id") val macrocycleId: Long? = null,
    @ColumnInfo(name = "started_at") val startedAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)

/** Opciona telesna masa (F19.1). */
@Entity(
    tableName = "body_metric",
    indices = [Index(value = ["local_date"], unique = true)],
)
data class BodyMetricEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "local_date") val localDate: LocalDate,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)

/** Efektivna konfiguracija pravila, adresirana sadržajem (unique hash); ne briše se. */
@Entity(
    tableName = "rule_config",
    indices = [Index(value = ["config_hash"], unique = true)],
)
data class RuleConfigEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "config_hash") val configHash: String,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)
