package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate

// T033 (DB 3.7): skelet. Tiket T033 dodaje sve kolone, enum konvertere i triggere u InjuryConstraints.

/** Režim povrede (jedna epizoda); jedan aktivan po regiji (`active_marker`). */
@Entity(
    tableName = "injury_state",
    foreignKeys = [
        ForeignKey(
            entity = InjuryStateEntity::class,
            parentColumns = ["id"],
            childColumns = ["previous_injury_state_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = SafetyEventEntity::class,
            parentColumns = ["id"],
            childColumns = ["safety_event_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["region", "active_marker"], unique = true),
        Index(value = ["previous_injury_state_id"]),
        Index(value = ["safety_event_id"]),
    ],
)
data class InjuryStateEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "region", defaultValue = "'elbow'") val region: String = "elbow",
    @ColumnInfo(name = "previous_injury_state_id") val previousInjuryStateId: Long? = null,
    @ColumnInfo(name = "safety_event_id") val safetyEventId: Long? = null,
    @ColumnInfo(name = "active_marker", defaultValue = "1") val activeMarker: Int? = 1,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)

/** Odluka o L/P fazi, vezana za epizodu; jedna otvorena po vrsti faze (`open_marker`). */
@Entity(
    tableName = "phase_decision",
    foreignKeys = [
        ForeignKey(
            entity = InjuryStateEntity::class,
            parentColumns = ["id"],
            childColumns = ["injury_state_id"],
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
        Index(value = ["injury_state_id", "phase_kind", "open_marker"], unique = true),
        Index(value = ["plan_version_id"]),
        Index(value = ["rule_config_id"]),
    ],
)
data class PhaseDecisionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "injury_state_id") val injuryStateId: Long,
    @ColumnInfo(name = "phase_kind") val phaseKind: String,
    @ColumnInfo(name = "plan_version_id") val planVersionId: Long? = null,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long,
    @ColumnInfo(name = "open_marker", defaultValue = "1") val openMarker: Int? = 1,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)

/** Bol po momentu, regiji, strani i lokaciji; unique po prirodnom ključu (idempotentan upis). */
@Entity(
    tableName = "pain_log",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = ReadinessLogEntity::class,
            parentColumns = ["id"],
            childColumns = ["readiness_log_id"],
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
        Index(value = ["reference_date", "moment", "region", "side", "location"], unique = true),
        Index(value = ["injury_state_id", "reference_date"]),
        Index(value = ["session_id"]),
        Index(value = ["readiness_log_id"]),
    ],
)
data class PainLogEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "reference_date") val referenceDate: LocalDate,
    @ColumnInfo(name = "moment") val moment: String,
    @ColumnInfo(name = "region") val region: String,
    @ColumnInfo(name = "side") val side: String,
    @ColumnInfo(name = "location", defaultValue = "'opste'") val location: String = "opste",
    @ColumnInfo(name = "session_id") val sessionId: Long? = null,
    @ColumnInfo(name = "readiness_log_id") val readinessLogId: Long? = null,
    @ColumnInfo(name = "injury_state_id") val injuryStateId: Long? = null,
    @ColumnInfo(name = "logged_at") val loggedAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
)

/** Hard stop (F17, AT11); nema override-a. */
@Entity(
    tableName = "safety_event",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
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
        Index(value = ["local_date"]),
        Index(value = ["resolved_at"]),
        Index(value = ["session_id"]),
        Index(value = ["injury_state_id"]),
    ],
)
data class SafetyEventEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "occurred_at") val occurredAt: Instant,
    @ColumnInfo(name = "local_date") val localDate: LocalDate,
    @ColumnInfo(name = "session_id") val sessionId: Long? = null,
    @ColumnInfo(name = "injury_state_id") val injuryStateId: Long? = null,
    @ColumnInfo(name = "resolved_at") val resolvedAt: Instant? = null,
)
