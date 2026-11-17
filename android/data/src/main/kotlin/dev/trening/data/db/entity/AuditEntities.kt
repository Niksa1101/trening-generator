package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.ReasonCode
import java.time.Instant
import java.time.LocalDate

// T030 (DB 3.10): obe tabele su append-only (`imm_state_transition`, `imm_audit_log` u ProfileConstraints).

/** Jedan red po komandi, sa idempotency ključem (DB 1.9, D102). */
@Entity(
    tableName = "state_transition",
    indices = [
        Index(value = ["idempotency_key"], unique = true),
        Index(value = ["entity_type", "entity_id", "occurred_at"]),
        Index(value = ["occurred_at"]),
    ],
)
data class StateTransitionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "idempotency_key") val idempotencyKey: String,
    /** Npr. `ConfirmPlanVersion`, `LockTestBattery`, `ActivateInjury`. */
    @ColumnInfo(name = "command") val command: String,
    @ColumnInfo(name = "status") val status: CommandStatus,
    /** Glavni entitet komande. */
    @ColumnInfo(name = "entity_type") val entityType: AuditEntity,
    /** Bez FK (polimorfno). */
    @ColumnInfo(name = "entity_id") val entityId: Long,
    @ColumnInfo(name = "from_state") val fromState: String? = null,
    @ColumnInfo(name = "to_state") val toState: String? = null,
    @ColumnInfo(name = "reason_code") val reasonCode: ReasonCode? = null,
    @ColumnInfo(name = "source") val source: ChangeSource,
    /** Rezultat koji se vraća pri ponovljenom ključu; razlog odbijanja (`stale`, guard). */
    @ColumnInfo(name = "result_json", defaultValue = "'{}'") val resultJson: String = "{}",
    @ColumnInfo(name = "occurred_at") val occurredAt: Instant,
)

/** Promena pojedinog entiteta ili odluka koju je napravila komanda (F21.2). Bez zdravstvenih vrednosti. */
@Entity(
    tableName = "audit_log",
    foreignKeys = [
        ForeignKey(
            entity = StateTransitionEntity::class,
            parentColumns = ["id"],
            childColumns = ["state_transition_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["entity_type", "entity_id", "occurred_at"]),
        Index(value = ["occurred_at"]),
        Index(value = ["state_transition_id"]),
    ],
)
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    /** Null za lenje sistemske upise bez komande. */
    @ColumnInfo(name = "state_transition_id") val stateTransitionId: Long? = null,
    @ColumnInfo(name = "entity_type") val entityType: AuditEntity,
    /** Bez FK (polimorfno). */
    @ColumnInfo(name = "entity_id") val entityId: Long,
    /** `<entitet>_<glagol>`, npr. `cycle_status_changed`, `safety_stop`, `backup_exported`. */
    @ColumnInfo(name = "event") val event: String,
    @ColumnInfo(name = "from_state") val fromState: String? = null,
    @ColumnInfo(name = "to_state") val toState: String? = null,
    @ColumnInfo(name = "reason_code") val reasonCode: ReasonCode? = null,
    @ColumnInfo(name = "source") val source: ChangeSource,
    /** Samo id-jevi i kodovi (`AuditDetails`), nikad zdravstvene vrednosti ni tajne. */
    @ColumnInfo(name = "details_json", defaultValue = "'{}'") val detailsJson: String = "{}",
    @ColumnInfo(name = "engine_version") val engineVersion: String? = null,
    @ColumnInfo(name = "occurred_at") val occurredAt: Instant,
    @ColumnInfo(name = "local_date") val localDate: LocalDate,
)
