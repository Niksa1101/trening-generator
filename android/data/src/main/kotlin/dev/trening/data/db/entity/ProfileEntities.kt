package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DataSource
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.Goal
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.model.ToleratedSource
import dev.trening.engine.model.WizardStep
import dev.trening.engine.rules.RuleConfigs
import java.time.Instant
import java.time.LocalDate

// T030 (DB 3.1): sve kolone iz DB-a; provere su u `ProfileConstraints`, konverteri u `ProfileConverters`.

/** Podrazumevani raspored (DB 3.1), isti kao SQL default `training_profile.schedule_json`. */
const val DEFAULT_SCHEDULE_JSON: String =
    """{"pon":"upper","uto":"noge","sre":"odmor","cet":"upper","pet":"noge","sub":"upper","ned":"odmor"}"""

/** Podrazumevani tekstovi rehaba i prehaba (DB 3.1). */
const val DEFAULT_REHAB_TEXT: String = "Rehab podlaktice"
const val DEFAULT_PREHAB_TEXT: String = "Prehab ramena"

/** Zona koja važi dok telefon ne javi drugu (DB 1.3). */
const val DEFAULT_TIMEZONE: String = "Europe/Belgrade"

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
    @ColumnInfo(name = "schedule_json", defaultValue = "'$DEFAULT_SCHEDULE_JSON'")
    val scheduleJson: String = DEFAULT_SCHEDULE_JSON,
    @ColumnInfo(name = "session_minutes_target") val sessionMinutesTarget: Int? = null,
    @ColumnInfo(name = "default_horizon_weeks", defaultValue = "26") val defaultHorizonWeeks: Int = 26,
    @ColumnInfo(name = "goal_answer_max", defaultValue = "0") val goalAnswerMax: Int = 0,
    @ColumnInfo(name = "goal_answer_izdrzljivost", defaultValue = "0") val goalAnswerIzdrzljivost: Int = 0,
    @ColumnInfo(name = "goal_answer_izgled", defaultValue = "0") val goalAnswerIzgled: Int = 0,
    @ColumnInfo(name = "priority_max_pct", defaultValue = "34") val priorityMaxPct: Int = 34,
    @ColumnInfo(name = "priority_izdrzljivost_pct", defaultValue = "33") val priorityIzdrzljivostPct: Int = 33,
    @ColumnInfo(name = "priority_izgled_pct", defaultValue = "33") val priorityIzgledPct: Int = 33,
    @ColumnInfo(name = "priority_tiebreak_goal") val priorityTiebreakGoal: Goal? = null,
    @ColumnInfo(name = "hashimoto", defaultValue = "0") val hashimoto: Boolean = false,
    @ColumnInfo(name = "thyroid_status") val thyroidStatus: ThyroidStatus? = null,
    @ColumnInfo(name = "medical_training_restriction", defaultValue = "0")
    val medicalTrainingRestriction: Boolean = false,
    @ColumnInfo(name = "rehab_enabled", defaultValue = "1") val rehabEnabled: Boolean = true,
    @ColumnInfo(name = "rehab_text", defaultValue = "'$DEFAULT_REHAB_TEXT'") val rehabText: String = DEFAULT_REHAB_TEXT,
    @ColumnInfo(name = "prehab_enabled", defaultValue = "1") val prehabEnabled: Boolean = true,
    @ColumnInfo(name = "prehab_text", defaultValue = "'$DEFAULT_PREHAB_TEXT'")
    val prehabText: String = DEFAULT_PREHAB_TEXT,
    @ColumnInfo(name = "rule_overrides_json", defaultValue = "'{}'") val ruleOverridesJson: String = "{}",
    @ColumnInfo(name = "timezone", defaultValue = "'$DEFAULT_TIMEZONE'") val timezone: String = DEFAULT_TIMEZONE,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)

/** Oprema (F13.3, F20.3): jedan red po komadu ili opciji; izbačena oprema dobija `retired_at` (istorija). */
@Entity(
    tableName = "equipment_item",
    indices = [Index(value = ["kind", "available"])],
)
data class EquipmentItemEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "kind") val kind: EquipmentKind,
    @ColumnInfo(name = "label") val label: String? = null,
    /** Samo `dumbbell`: grami **po bučici**. */
    @ColumnInfo(name = "load_g") val loadG: Int? = null,
    @ColumnInfo(name = "quantity", defaultValue = "1") val quantity: Int = 1,
    /** `support`, `low_bar`: visina u cm. */
    @ColumnInfo(name = "height_cm") val heightCm: Int? = null,
    /** `band`: redosled jačine 1-10. */
    @ColumnInfo(name = "resistance_rank") val resistanceRank: Int? = null,
    @ColumnInfo(name = "available", defaultValue = "1") val available: Boolean = true,
    @ColumnInfo(name = "added_at") val addedAt: Instant,
    @ColumnInfo(name = "retired_at") val retiredAt: Instant? = null,
)

/** Ograničenja koja korisnik unese (F13.3), pored pravila L/P faza iz engine-a. */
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
    indices = [Index(value = ["active_to"]), Index(value = ["injury_state_id"])],
)
data class UserRestrictionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "kind") val kind: RestrictionKind,
    /** Kod vežbe, porodice ili obrasca iz kataloga engine-a; null za `forbid_hang`. */
    @ColumnInfo(name = "target_code") val targetCode: String? = null,
    /** Za `limit_*` vrste (>= 0). */
    @ColumnInfo(name = "limit_value") val limitValue: Int? = null,
    @ColumnInfo(name = "region") val region: BodyRegion? = null,
    @ColumnInfo(name = "injury_state_id") val injuryStateId: Long? = null,
    @ColumnInfo(name = "active_from") val activeFrom: LocalDate,
    /** Null = još važi. */
    @ColumnInfo(name = "active_to") val activeTo: LocalDate? = null,
    @ColumnInfo(name = "note") val note: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)

/** Bezbolna referentna doza (ne donja granica, F17); jedan važeći red po vežbi i varijanti (marker, DB 1.6). */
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
    /** Kod iz kataloga engine-a (`ExerciseCode`). */
    @ColumnInfo(name = "exercise_code") val exerciseCode: String,
    /** Varijanta ili kontekst (guma, visina); NOT NULL zbog unique indeksa. */
    @ColumnInfo(name = "variant_code", defaultValue = "'std'") val variantCode: String = "std",
    @ColumnInfo(name = "reps_per_set") val repsPerSet: Int? = null,
    @ColumnInfo(name = "total_per_session") val totalPerSession: Int? = null,
    @ColumnInfo(name = "source") val source: ToleratedSource,
    @ColumnInfo(name = "source_session_id") val sourceSessionId: Long? = null,
    @ColumnInfo(name = "injury_state_id") val injuryStateId: Long? = null,
    @ColumnInfo(name = "observed_on") val observedOn: LocalDate,
    @ColumnInfo(name = "context_note") val contextNote: String? = null,
    /** 1 = važeći red, null = zamenjen (tada je `superseded_at` upisan). */
    @ColumnInfo(name = "current_marker", defaultValue = "1") val currentMarker: Int? = 1,
    @ColumnInfo(name = "superseded_at") val supersededAt: Instant? = null,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)

/** Singleton (id = 1): autosave wizarda (F13.1); briše se u transakciji završetka (D103). */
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
    @ColumnInfo(name = "step", defaultValue = "'goals'") val step: WizardStep = WizardStep.GOALS,
    @ColumnInfo(name = "payload_json", defaultValue = "'{}'") val payloadJson: String = "{}",
    /** Nacrt makrociklusa posle koraka `proposal`. */
    @ColumnInfo(name = "macrocycle_id") val macrocycleId: Long? = null,
    /** UUID za idempotentan završetak. */
    @ColumnInfo(name = "completion_key") val completionKey: String,
    @ColumnInfo(name = "started_at") val startedAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)

/** Opciona telesna masa (F19.1), jedan red po danu. */
@Entity(
    tableName = "body_metric",
    indices = [Index(value = ["local_date"], unique = true)],
)
data class BodyMetricEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "local_date") val localDate: LocalDate,
    @ColumnInfo(name = "mass_g") val massG: Int,
    @ColumnInfo(name = "source", defaultValue = "'manual'") val source: DataSource = DataSource.MANUAL,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)

/**
 * Efektivna konfiguracija pravila, adresirana sadržajem (unique hash); ne briše se i ne menja (`imm_rule_config`).
 * Podrazumevane vrednosti `engineVersion`, `ruleConfigVersion`, `overridesJson` i `effectiveJson` služe samo
 * testovima koji trebaju bilo koji red; prave redove pravi `RuleConfigMapper`.
 */
@Entity(
    tableName = "rule_config",
    indices = [Index(value = ["config_hash"], unique = true)],
)
data class RuleConfigEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    /** SHA-256 kanonskog `effective_json`. */
    @ColumnInfo(name = "config_hash") val configHash: String,
    @ColumnInfo(name = "engine_version") val engineVersion: String = ENGINE_VERSION,
    /** Verzija podrazumevanih pravila u engine-u (`RuleConfig.id`). */
    @ColumnInfo(name = "rule_config_version") val ruleConfigVersion: String = RuleConfigs.V1_ID,
    @ColumnInfo(name = "overrides_json", defaultValue = "'{}'") val overridesJson: String = "{}",
    @ColumnInfo(name = "effective_json") val effectiveJson: String = "{}",
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)
