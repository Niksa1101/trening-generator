package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

// T030 (DB 3.10): skelet. Tiket T030 dodaje kolone i `imm_*` triggere (append-only) u ProfileConstraints.

/** Jedan red po komandi, sa idempotency ključem (DB 1.9, D92). */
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
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "entity_id") val entityId: Long,
    @ColumnInfo(name = "occurred_at") val occurredAt: Instant,
)

/** Promena pojedinog entiteta ili odluka koju je napravila komanda (F21.2). */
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
    @ColumnInfo(name = "state_transition_id") val stateTransitionId: Long? = null,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "entity_id") val entityId: Long,
    @ColumnInfo(name = "occurred_at") val occurredAt: Instant,
)
