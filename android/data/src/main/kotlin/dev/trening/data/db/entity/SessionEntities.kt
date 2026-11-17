package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DataSource
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RehabKind
import dev.trening.engine.model.SessionEndReason
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import java.time.Instant
import java.time.LocalDate

// T032 (DB 3.6): sve kolone; provere su u `PlanConstraints`, enum konverteri u `PlanConverters`.

/** Jedan trening (ili test) dan; unique `local_date`. Dan bez reda je `planned`. */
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
        Index(value = ["status"]),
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
    /** Odobren dan (`plan` sloj) na kom se sesija zasniva. */
    @ColumnInfo(name = "plan_day_id") val planDayId: Long,
    @ColumnInfo(name = "status", defaultValue = "'planned'") val status: SessionStatus = SessionStatus.PLANNED,
    @ColumnInfo(name = "readiness_log_id") val readinessLogId: Long? = null,
    /** I `missing` kad nema check-in-a. */
    @ColumnInfo(name = "readiness_status") val readinessStatus: ReadinessStatus? = null,
    /** Reason kodovi evaluacije, JSON niz. */
    @ColumnInfo(name = "readiness_reasons_json", defaultValue = "'[]'") val readinessReasonsJson: String = "[]",
    /** Verzija engine-a koja je napravila snapshot. */
    @ColumnInfo(name = "engine_version") val engineVersion: String? = null,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long? = null,
    @ColumnInfo(name = "started_at") val startedAt: Instant? = null,
    @ColumnInfo(name = "ended_at") val endedAt: Instant? = null,
    /** Post-workout, 1-600. */
    @ColumnInfo(name = "duration_min") val durationMin: Int? = null,
    /** 1-10. */
    @ColumnInfo(name = "session_rpe") val sessionRpe: Int? = null,
    @ColumnInfo(name = "end_reason") val endReason: SessionEndReason? = null,
    /** Obavezan kad je `status = skipped`. */
    @ColumnInfo(name = "skip_reason") val skipReason: SkipReason? = null,
    /** Najviše 2000 znakova. */
    @ColumnInfo(name = "note") val note: String? = null,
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
    /** Denormalizovano; trigger proverava da stavka pripada ovoj sesiji. */
    @ColumnInfo(name = "session_id") val sessionId: Long,
    @ColumnInfo(name = "set_index") val setIndex: Int,
    /** Kopija cilja iz snapshot-a (D44 `setTarget`). */
    @ColumnInfo(name = "target_reps") val targetReps: Int? = null,
    @ColumnInfo(name = "target_duration_sec") val targetDurationSec: Int? = null,
    /** 0-999; `null` = cilj. */
    @ColumnInfo(name = "actual_reps") val actualReps: Int? = null,
    @ColumnInfo(name = "actual_duration_sec") val actualDurationSec: Int? = null,
    @ColumnInfo(name = "done", defaultValue = "1") val done: Boolean = true,
    /** Obavezan kad je `done = 0` (F16.1). */
    @ColumnInfo(name = "skip_reason") val skipReason: SkipReason? = null,
    @ColumnInfo(name = "rir") val rir: Int? = null,
    /** Poslednja relevantna radna serija glavne vežbe. */
    @ColumnInfo(name = "is_rir_reference", defaultValue = "0") val isRirReference: Boolean = false,
    /** EMOM interval bez gubitka tehnike. */
    @ColumnInfo(name = "technique_ok") val techniqueOk: Boolean? = null,
    /** Stvarna težina po bučici, u gramima. */
    @ColumnInfo(name = "load_g") val loadG: Int? = null,
    @ColumnInfo(name = "support_height_cm") val supportHeightCm: Int? = null,
    @ColumnInfo(name = "band_label") val bandLabel: String? = null,
    @ColumnInfo(name = "logged_at") val loggedAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
)

/**
 * Vidljiva izmena doze sa razlogom (F16.2, F21.1); tačno jedno od `session_id` / `plan_version_id`.
 * Kaskada uz session snapshot ili reviziju plana.
 */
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
    @ColumnInfo(name = "scope") val scope: AdjustmentScope,
    @ColumnInfo(name = "action") val action: AdjustmentAction,
    /** Cilj izmene (u snapshot-u ili novoj reviziji). */
    @ColumnInfo(name = "plan_day_id") val planDayId: Long? = null,
    @ColumnInfo(name = "plan_block_id") val planBlockId: Long? = null,
    @ColumnInfo(name = "plan_item_id") val planItemId: Long? = null,
    @ColumnInfo(name = "set_index") val setIndex: Int? = null,
    @ColumnInfo(name = "reason_code") val reasonCode: ReasonCode,
    @ColumnInfo(name = "source") val source: ChangeSource,
    /** Prethodna doza (`db/mapper/DoseJson`): `{sets, reps, repsScheme, durationSec, pctBp, restSec, ...}`. */
    @ColumnInfo(name = "before_json") val beforeJson: String? = null,
    /** Nova doza; `null` = uklonjeno. */
    @ColumnInfo(name = "after_json") val afterJson: String? = null,
    @ColumnInfo(name = "explanation") val explanation: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)

/** Dnevni check-in (F16.1, D78); unique `local_date` (jedan po danu). Bol po regiji je u `pain_log`. */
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
    /** Ručno, 0-960. */
    @ColumnInfo(name = "sleep_min") val sleepMin: Int? = null,
    /** 1-5. */
    @ColumnInfo(name = "sleep_quality") val sleepQuality: Int? = null,
    @ColumnInfo(name = "sleep_source", defaultValue = "'manual'") val sleepSource: DataSource = DataSource.MANUAL,
    @ColumnInfo(name = "energy") val energy: Int? = null,
    @ColumnInfo(name = "fatigue") val fatigue: Int? = null,
    @ColumnInfo(name = "stress") val stress: Int? = null,
    @ColumnInfo(name = "new_symptoms") val newSymptoms: Boolean? = null,
    /** Najviše 1000 znakova. */
    @ColumnInfo(name = "symptoms_note") val symptomsNote: String? = null,
    /** Opciono, 30-220. */
    @ColumnInfo(name = "morning_hr_bpm") val morningHrBpm: Int? = null,
    @ColumnInfo(name = "hr_source") val hrSource: DataSource? = null,
    /** Prošireni upitnik samo pri signalu. */
    @ColumnInfo(name = "extended_json") val extendedJson: String? = null,
    /** Evaluacija engine-a. */
    @ColumnInfo(name = "status") val status: ReadinessStatus,
    /** Svi signali, bez prosečnog skora (JSON niz). */
    @ColumnInfo(name = "status_reasons_json", defaultValue = "'[]'") val statusReasonsJson: String = "[]",
    /** 0-100. */
    @ColumnInfo(name = "input_completeness_pct") val inputCompletenessPct: Int,
    @ColumnInfo(name = "engine_version") val engineVersion: String,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
)

/** Tekstualni rehab/prehab (F9, F17); unique `(local_date, kind)`. */
@Entity(
    tableName = "rehab_log",
    indices = [Index(value = ["local_date", "kind"], unique = true)],
)
data class RehabLogEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "local_date") val localDate: LocalDate,
    @ColumnInfo(name = "kind") val kind: RehabKind,
    @ColumnInfo(name = "done", defaultValue = "1") val done: Boolean = true,
    /** 1-180. */
    @ColumnInfo(name = "minutes") val minutes: Int? = null,
    /** Najviše 500 znakova. */
    @ColumnInfo(name = "dose_note") val doseNote: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)
