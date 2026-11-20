package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.RetestReadiness
import java.time.Instant
import java.time.LocalDate

// T033 (DB 3.8): prelazne faze. Provere su u InjuryConstraints, konverteri u InjuryConverters.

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
        Index(value = ["cycle_id", "planned_start_date"]),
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
    @ColumnInfo(name = "type") val type: RecoveryPhaseType,
    @ColumnInfo(name = "status") val status: RecoveryStatus,
    @ColumnInfo(name = "planned_start_date") val plannedStartDate: LocalDate,
    @ColumnInfo(name = "planned_end_date") val plannedEndDate: LocalDate,
    @ColumnInfo(name = "actual_start_date") val actualStartDate: LocalDate? = null,
    @ColumnInfo(name = "actual_end_date") val actualEndDate: LocalDate? = null,
    /** Indeks nedelje šablona pri ulasku u fazu. */
    @ColumnInfo(name = "paused_template_week") val pausedTemplateWeek: Int? = null,
    /** Nedelja šablona od koje se nastavlja (ponavljanje prethodne podnošljive ili naredne modifikovane). */
    @ColumnInfo(name = "resume_template_week") val resumeTemplateWeek: Int? = null,
    /** Preživela faza kad je ova spojena (`status = merged` ⇔ nije NULL). */
    @ColumnInfo(name = "merged_into_id") val mergedIntoId: Long? = null,
    /** Najstrožiji modifikatori po dimenziji (L/P, tolerisano, deload plafon); sirov JSON. */
    @ColumnInfo(name = "constraints_json", defaultValue = "'{}'") val constraintsJson: String = "{}",
    /** Reason kodovi i dokazi (trend F16.3); sirov JSON niz. */
    @ColumnInfo(name = "reasons_json", defaultValue = "'[]'") val reasonsJson: String = "[]",
    /** Ishod spremnosti za retest pri izlazu iz bridge, pauze ili tapera. */
    @ColumnInfo(name = "readiness_outcome") val readinessOutcome: RetestReadiness? = null,
    @ColumnInfo(name = "plan_version_id") val planVersionId: Long? = null,
    @ColumnInfo(name = "engine_version") val engineVersion: String,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long,
    /** `cycle.version` na kom je faza zasnovana. */
    @ColumnInfo(name = "based_on_version") val basedOnVersion: Int,
    /** 1 ⇔ status `proposed` (DB 1.6); inače NULL. */
    @ColumnInfo(name = "open_marker")
    val openMarker: Int? = if (status == RecoveryStatus.PROPOSED) 1 else null,
    @ColumnInfo(name = "proposed_at") val proposedAt: Instant,
    @ColumnInfo(name = "decided_at") val decidedAt: Instant? = null,
    @ColumnInfo(name = "decided_by") val decidedBy: ChangeSource? = null,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)
