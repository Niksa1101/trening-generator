package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.ReasonCode
import java.time.Instant
import java.time.LocalDate

// T031 (DB 3.2): sve kolone; provere (`chk_*`, `imm_*`) su u `MacrocycleConstraints`, enum konverteri u
// `MacrocycleConverters`. Markeri se izvode iz statusa (`EntityMarkers`), pa pozivalac ne pogađa vrednost.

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
        Index(value = ["status"]),
        Index(value = ["current_revision_id"]),
        Index(value = ["previous_macrocycle_id"]),
    ],
)
data class MacrocycleEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "status", defaultValue = "'draft'") val status: MacrocycleStatus = MacrocycleStatus.DRAFT,
    @ColumnInfo(name = "horizon_weeks") val horizonWeeks: Int,
    @ColumnInfo(name = "start_date") val startDate: LocalDate,
    /** Okvirni horizont (nije obaveza). */
    @ColumnInfo(name = "target_end_date") val targetEndDate: LocalDate,
    /** Iz simulacije važeće revizije. */
    @ColumnInfo(name = "planned_end_date") val plannedEndDate: LocalDate? = null,
    @ColumnInfo(name = "actual_end_date") val actualEndDate: LocalDate? = null,
    @ColumnInfo(name = "current_revision_id") val currentRevisionId: Long? = null,
    @ColumnInfo(name = "previous_macrocycle_id") val previousMacrocycleId: Long? = null,
    /** 1 ⇔ status `draft`/`active`/`review` (trigger `chk_macrocycle_marker`); `EntityMarkers.activeMacrocycle`. */
    @ColumnInfo(name = "active_marker", defaultValue = "1") val activeMarker: Int? = EntityMarkers.ONE,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "activated_at") val activatedAt: Instant? = null,
    @ColumnInfo(name = "completed_at") val completedAt: Instant? = null,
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
        Index(value = ["macrocycle_id", "status"]),
        Index(value = ["rule_config_id"]),
    ],
)
data class MacrocycleRevisionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "macrocycle_id") val macrocycleId: Long,
    @ColumnInfo(name = "revision_no") val revisionNo: Int,
    @ColumnInfo(name = "status", defaultValue = "'proposed'") val status: DecisionStatus = DecisionStatus.PROPOSED,
    @ColumnInfo(name = "reason_code") val reasonCode: ReasonCode,
    @ColumnInfo(name = "source") val source: ChangeSource,
    @ColumnInfo(name = "priority_max_pct") val priorityMaxPct: Int,
    @ColumnInfo(name = "priority_izdrzljivost_pct") val priorityIzdrzljivostPct: Int,
    @ColumnInfo(name = "priority_izgled_pct") val priorityIzgledPct: Int,
    @ColumnInfo(name = "horizon_weeks") val horizonWeeks: Int,
    /** Simulacija trajanja (test, razvoj, prelaz, deljen retest). */
    @ColumnInfo(name = "planned_end_date") val plannedEndDate: LocalDate,
    /** Serijalizovana `List<PlannedCycle>` (`MacrocycleMappers`, D214-data). */
    @ColumnInfo(name = "planned_cycles_json") val plannedCyclesJson: String,
    @ColumnInfo(name = "deficit_json", defaultValue = "'{}'") val deficitJson: String = "{}",
    /** 2-3 rečenice, najviše 600 znakova. */
    @ColumnInfo(name = "explanation") val explanation: String,
    @ColumnInfo(name = "engine_version") val engineVersion: String,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long,
    /** Sirov snapshot ulaza `buildMacrocycle` / `recommendNextCycle` (DB 1.5, bez konvertera). */
    @ColumnInfo(name = "inputs_json") val inputsJson: String,
    @ColumnInfo(name = "inputs_hash") val inputsHash: String,
    /** `macrocycle.version` u trenutku računanja. */
    @ColumnInfo(name = "based_on_version") val basedOnVersion: Int,
    /** 1 ⇔ status `proposed` (trigger `chk_macrocycle_revision_marker`). */
    @ColumnInfo(name = "open_marker", defaultValue = "1") val openMarker: Int? = EntityMarkers.ONE,
    @ColumnInfo(name = "proposed_at") val proposedAt: Instant,
    @ColumnInfo(name = "decided_at") val decidedAt: Instant? = null,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)
