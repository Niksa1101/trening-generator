package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.PlanLayer
import dev.trening.engine.model.PlanVersionKind
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import java.time.Instant
import java.time.LocalDate

// T032 (DB 3.5): sve kolone; provere i nepromenljivost su u `PlanConstraints`, enum konverteri u `PlanConverters`.
// Kompozicija plana: plan_version -> plan_week -> plan_day -> plan_block -> plan_item (CASCADE, DB 1.7).
// Procenti su u basis points (`*_bp`, 10000 = 100%), masa u gramima (`*_g`); JSON kolone su sirov `String`
// (tipizovan pristup daje `db/mapper`, čitanje preko `EngineStorageJson`, D121).

/** Vrednosti marker kolone `plan_version.open_marker` (DB 1.6): 1 ⇔ `proposed`, inače `NULL`. */
object PlanMarkers {
    const val ONE = 1

    fun openProposal(status: DecisionStatus): Int? = if (status == DecisionStatus.PROPOSED) ONE else null
}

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
        Index(value = ["cycle_id", "status"]),
        Index(value = ["parent_version_id"]),
        Index(value = ["rule_config_id"]),
    ],
)
data class PlanVersionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "cycle_id") val cycleId: Long,
    /** Baseline = 1; `kind = baseline` ⇔ `revision_no = 1`. */
    @ColumnInfo(name = "revision_no") val revisionNo: Int,
    @ColumnInfo(name = "kind") val kind: PlanVersionKind,
    @ColumnInfo(name = "status", defaultValue = "'proposed'") val status: DecisionStatus = DecisionStatus.PROPOSED,
    /** `week`, `cycle` ili `macrocycle`. */
    @ColumnInfo(name = "scope", defaultValue = "'cycle'") val scope: AdjustmentScope = AdjustmentScope.CYCLE,
    /** Revizija koju ova zamenjuje od `effective_from`. */
    @ColumnInfo(name = "parent_version_id") val parentVersionId: Long? = null,
    /** Prvi preračunati dan. */
    @ColumnInfo(name = "effective_from") val effectiveFrom: LocalDate,
    /** `null` = do kraja ciklusa. */
    @ColumnInfo(name = "effective_to") val effectiveTo: LocalDate? = null,
    @ColumnInfo(name = "reason_code") val reasonCode: ReasonCode,
    @ColumnInfo(name = "source") val source: ChangeSource,
    /** Najviše 600 znakova. */
    @ColumnInfo(name = "explanation") val explanation: String? = null,
    /** Sažetak razlike za ekran potvrde (dani, serije, volumen po porodici). */
    @ColumnInfo(name = "diff_summary_json", defaultValue = "'{}'") val diffSummaryJson: String = "{}",
    @ColumnInfo(name = "engine_version") val engineVersion: String,
    @ColumnInfo(name = "template_version") val templateVersion: String,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long,
    /** Sirov snapshot ulaza koji je napravio engine; nikad se ne parsira i ponovo upisuje (DB 1.5). */
    @ColumnInfo(name = "inputs_json") val inputsJson: String,
    /** SHA-256 kanonskog ulaza. */
    @ColumnInfo(name = "inputs_hash") val inputsHash: String,
    /** SHA-256 izlaza (determinizam, AT26). */
    @ColumnInfo(name = "output_hash") val outputHash: String,
    /** `cycle.version` u trenutku računanja. */
    @ColumnInfo(name = "based_on_version") val basedOnVersion: Int,
    @ColumnInfo(name = "open_marker", defaultValue = "1") val openMarker: Int? = PlanMarkers.openProposal(status),
    @ColumnInfo(name = "proposed_at") val proposedAt: Instant,
    @ColumnInfo(name = "decided_at") val decidedAt: Instant? = null,
    @ColumnInfo(name = "decided_by") val decidedBy: ChangeSource? = null,
    /** Dani odbijene ili zastarele revizije su obrisani (DB 7.1); zaglavlje ostaje. */
    @ColumnInfo(name = "pruned_at") val prunedAt: Instant? = null,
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
    @ColumnInfo(name = "base_code") val baseCode: TestCode,
    @ColumnInfo(name = "training_max_revision_id") val trainingMaxRevisionId: Long,
)

/** Nedelja plana. Revizija od sredine nedelje ima svoj red za tu nedelju (prikaz grupiše dane po `week_index`). */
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
    @ColumnInfo(name = "week_kind") val weekKind: WeekKind,
    @ColumnInfo(name = "template_week") val templateWeek: Int? = null,
    @ColumnInfo(name = "start_date") val startDate: LocalDate,
    @ColumnInfo(name = "end_date") val endDate: LocalDate,
    @ColumnInfo(name = "recovery_phase_id") val recoveryPhaseId: Long? = null,
    /** Dani šablona izostavljeni zbog rasporeda (v1 `OmittedDay`), JSON niz. */
    @ColumnInfo(name = "omitted_json", defaultValue = "'[]'") val omittedJson: String = "[]",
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
        Index(value = ["cycle_id", "date"]),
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
    @ColumnInfo(name = "layer", defaultValue = "'plan'") val layer: PlanLayer = PlanLayer.PLAN,
    /** Samo `layer = session`: sesija kojoj snapshot pripada (unique). */
    @ColumnInfo(name = "session_id") val sessionId: Long? = null,
    /** Odobren dan iz kog je snapshot kopiran. */
    @ColumnInfo(name = "source_plan_day_id") val sourcePlanDayId: Long? = null,
    @ColumnInfo(name = "date") val date: LocalDate,
    @ColumnInfo(name = "week_index") val weekIndex: Int,
    @ColumnInfo(name = "day_type") val dayType: DayType,
    @ColumnInfo(name = "day_role") val dayRole: TrainingDayRole,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "template_week") val templateWeek: Int? = null,
    @ColumnInfo(name = "template_day") val templateDay: Int? = null,
    @ColumnInfo(name = "elbow_phase") val elbowPhase: ElbowPhase? = null,
    @ColumnInfo(name = "dips_phase") val dipsPhase: DipsPhase? = null,
    @ColumnInfo(name = "notes") val notes: String? = null,
    /** Modifikatori pipeline-a na nivou dana (JSON niz, `db/mapper/ProvenanceJson`). */
    @ColumnInfo(name = "provenance_json", defaultValue = "'[]'") val provenanceJson: String = "[]",
    /** Samo `layer = plan`; 1 = važeći dan za datum. */
    @ColumnInfo(name = "current_marker") val currentMarker: Int? = null,
    @ColumnInfo(name = "superseded_at") val supersededAt: Instant? = null,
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
    @ColumnInfo(name = "kind") val kind: BlockKind,
    @ColumnInfo(name = "label") val label: String? = null,
    @ColumnInfo(name = "sets") val sets: Int? = null,
    @ColumnInfo(name = "rest_kind") val restKind: RestKind,
    @ColumnInfo(name = "rest_sec") val restSec: Int? = null,
    @ColumnInfo(name = "rest_per_rep_sec") val restPerRepSec: Int? = null,
    @ColumnInfo(name = "emom_interval_sec") val emomIntervalSec: Int? = null,
    @ColumnInfo(name = "text") val text: String? = null,
    /** `BlockMeta` (tempo, peak, holds, penalty...), JSON objekat. */
    @ColumnInfo(name = "meta_json", defaultValue = "'{}'") val metaJson: String = "{}",
    /** Razlozi izmena bloka (budžet, deload, povreda), JSON niz. */
    @ColumnInfo(name = "provenance_json", defaultValue = "'[]'") val provenanceJson: String = "[]",
    /** Snapshot: odobren blok iz kog je kopiran. */
    @ColumnInfo(name = "source_block_id") val sourceBlockId: Long? = null,
)

/** Stavka (vežba) bloka. Tačno jedno od `reps`, `reps_scheme_json`, `duration_sec` je zadato. */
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
        Index(value = ["exercise_code"]),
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
    /** Kod vežbe iz kataloga engine-a (`ExerciseCode`). */
    @ColumnInfo(name = "exercise_code") val exerciseCode: String,
    @ColumnInfo(name = "variant_code", defaultValue = "'std'") val variantCode: String = "std",
    @ColumnInfo(name = "role", defaultValue = "'main'") val role: ItemRole = ItemRole.MAIN,
    @ColumnInfo(name = "base_code") val baseCode: TestCode? = null,
    /** Vrednost TM-a korišćena u formuli. */
    @ColumnInfo(name = "base_value") val baseValue: Int? = null,
    @ColumnInfo(name = "training_max_revision_id") val trainingMaxRevisionId: Long? = null,
    /** Procenat posle plafona, basis points. */
    @ColumnInfo(name = "pct_bp") val pctBp: Int? = null,
    /** Procenat iz šablona, basis points. */
    @ColumnInfo(name = "planned_pct_bp") val plannedPctBp: Int? = null,
    @ColumnInfo(name = "reps") val reps: Int? = null,
    @ColumnInfo(name = "reps_scheme_json") val repsSchemeJson: String? = null,
    @ColumnInfo(name = "duration_sec") val durationSec: Int? = null,
    @ColumnInfo(name = "per_leg", defaultValue = "0") val perLeg: Boolean = false,
    /** Jednostrano (bučica). */
    @ColumnInfo(name = "unilateral", defaultValue = "0") val unilateral: Boolean = false,
    @ColumnInfo(name = "band_label") val bandLabel: String? = null,
    /** Kg po bučici, u gramima. */
    @ColumnInfo(name = "load_g") val loadG: Int? = null,
    @ColumnInfo(name = "support_height_cm") val supportHeightCm: Int? = null,
    @ColumnInfo(name = "tempo") val tempo: String? = null,
    @ColumnInfo(name = "target_rir") val targetRir: Int? = null,
    @ColumnInfo(name = "rep_range_min") val repRangeMin: Int? = null,
    @ColumnInfo(name = "rep_range_max") val repRangeMax: Int? = null,
    @ColumnInfo(name = "substituted_from") val substitutedFrom: String? = null,
    /** Incline kao P zamena (F20.2): ne pretvara se u decline. */
    @ColumnInfo(name = "rehab_substitution", defaultValue = "0") val rehabSubstitution: Boolean = false,
    @ColumnInfo(name = "note") val note: String? = null,
    /** Poreklo svake izmene (F21.1), JSON niz. */
    @ColumnInfo(name = "provenance_json", defaultValue = "'[]'") val provenanceJson: String = "[]",
    /** Snapshot: odobrena stavka iz koje je kopirana. */
    @ColumnInfo(name = "source_item_id") val sourceItemId: Long? = null,
    /** Samo `session` sloj: serije >= ovog indeksa su prekinute (bezbednosni prekid). */
    @ColumnInfo(name = "cancelled_from_set") val cancelledFromSet: Int? = null,
    @ColumnInfo(name = "cancel_reason_code") val cancelReasonCode: ReasonCode? = null,
)
