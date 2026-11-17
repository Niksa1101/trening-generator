package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.InjuryActivationSource
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PhaseTrigger
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.Side
import java.time.Instant
import java.time.LocalDate

// T033 (DB 3.7): povreda i bezbednost. Provere su u InjuryConstraints, konverteri u InjuryConverters.
// Markeri su usklađeni sa statusom (DB 1.6): podrazumevana vrednost markera se izvodi iz statusa.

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
    @ColumnInfo(name = "region", defaultValue = "'elbow'") val region: BodyRegion = BodyRegion.ELBOW,
    @ColumnInfo(name = "status", defaultValue = "'active'") val status: InjuryStatus = InjuryStatus.ACTIVE,
    @ColumnInfo(name = "activation_source") val activationSource: InjuryActivationSource,
    @ColumnInfo(name = "previous_injury_state_id") val previousInjuryStateId: Long? = null,
    @ColumnInfo(name = "safety_event_id") val safetyEventId: Long? = null,
    @ColumnInfo(name = "activated_on") val activatedOn: LocalDate,
    @ColumnInfo(name = "activated_at") val activatedAt: Instant,
    @ColumnInfo(name = "resolved_on") val resolvedOn: LocalDate? = null,
    @ColumnInfo(name = "resolved_at") val resolvedAt: Instant? = null,
    /** Keš poslednje potvrđene odluke za L (invarijanta: jednako `to_phase` poslednje `confirmed` odluke). */
    @ColumnInfo(name = "current_l_phase") val currentLPhase: ElbowPhase? = null,
    @ColumnInfo(name = "current_p_phase") val currentPPhase: DipsPhase? = null,
    @ColumnInfo(name = "l_phase_since") val lPhaseSince: LocalDate? = null,
    @ColumnInfo(name = "p_phase_since") val pPhaseSince: LocalDate? = null,
    /** 1 ⇔ status nije `resolved` (DB 1.6); inače NULL. */
    @ColumnInfo(name = "active_marker", defaultValue = "1")
    val activeMarker: Int? = if (status == InjuryStatus.RESOLVED) null else 1,
    @ColumnInfo(name = "note") val note: String? = null,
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
        Index(value = ["injury_state_id", "phase_kind", "status", "decided_at"]),
        Index(value = ["plan_version_id"]),
        Index(value = ["rule_config_id"]),
    ],
)
data class PhaseDecisionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "injury_state_id") val injuryStateId: Long,
    @ColumnInfo(name = "phase_kind") val phaseKind: PhaseKind,
    /** Kod faze (`L0`..`L4` ili `P0`..`P4`, po `phase_kind`); null za `pocetna`. */
    @ColumnInfo(name = "from_phase") val fromPhase: String? = null,
    @ColumnInfo(name = "to_phase") val toPhase: String,
    @ColumnInfo(name = "decision") val decision: PhaseDecisionKind,
    @ColumnInfo(name = "trigger") val trigger: PhaseTrigger,
    @ColumnInfo(name = "status", defaultValue = "'proposed'") val status: DecisionStatus = DecisionStatus.PROPOSED,
    /** `{painLogIds, worst, windowStart, trainings, completeness, reason}`; sirov JSON (`PhaseEvidence`). */
    @ColumnInfo(name = "evidence_json", defaultValue = "'{}'") val evidenceJson: String = "{}",
    @ColumnInfo(name = "explanation") val explanation: String? = null,
    @ColumnInfo(name = "effective_from") val effectiveFrom: LocalDate? = null,
    @ColumnInfo(name = "plan_version_id") val planVersionId: Long? = null,
    @ColumnInfo(name = "engine_version") val engineVersion: String,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long,
    /** `injury_state.version` na kom je odluka zasnovana (provera zastarelosti). */
    @ColumnInfo(name = "based_on_version") val basedOnVersion: Int,
    /** 1 ⇔ status `proposed` (DB 1.6); inače NULL. */
    @ColumnInfo(name = "open_marker", defaultValue = "1")
    val openMarker: Int? = if (status == DecisionStatus.PROPOSED) 1 else null,
    @ColumnInfo(name = "proposed_at") val proposedAt: Instant,
    @ColumnInfo(name = "decided_at") val decidedAt: Instant? = null,
    @ColumnInfo(name = "decided_by") val decidedBy: ChangeSource? = null,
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
    /** Dan treninga na koji se odnosi (za `pre_treninga` dan check-in-a). */
    @ColumnInfo(name = "reference_date") val referenceDate: LocalDate,
    @ColumnInfo(name = "moment") val moment: PainMoment,
    @ColumnInfo(name = "region") val region: BodyRegion,
    @ColumnInfo(name = "side") val side: Side,
    /** NOT NULL da bi unique ključ radio; `opste` za regije koje nisu lakat, lakat: `spolja` ili `unutra`. */
    @ColumnInfo(name = "location", defaultValue = "'opste'") val location: PainLocation = PainLocation.OPSTE,
    @ColumnInfo(name = "score") val score: Int,
    @ColumnInfo(name = "rom") val rom: RomStatus? = null,
    @ColumnInfo(name = "function_loss") val functionLoss: FunctionLoss? = null,
    @ColumnInfo(name = "session_id") val sessionId: Long? = null,
    @ColumnInfo(name = "readiness_log_id") val readinessLogId: Long? = null,
    @ColumnInfo(name = "injury_state_id") val injuryStateId: Long? = null,
    /** Kod vežbe kao tekst (katalog može da se menja; nepoznat kod ne sme da obori čitanje). */
    @ColumnInfo(name = "exercise_code") val exerciseCode: String? = null,
    @ColumnInfo(name = "note") val note: String? = null,
    /** Prvi unos; izmena ga ne menja (D45). */
    @ColumnInfo(name = "logged_at") val loggedAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
)

/** Hard stop (F17, AT11); nema override-a (nema nijedne kolone za zaobilaženje). */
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
    /** JSON niz kodova `safety_symptom`, neprazan. */
    @ColumnInfo(name = "symptoms_json") val symptomsJson: String,
    @ColumnInfo(name = "region") val region: BodyRegion? = null,
    @ColumnInfo(name = "side") val side: Side? = null,
    @ColumnInfo(name = "action") val action: SafetyAction,
    /** Kod uputstva iz engine-a; tekst gradi `:app`. */
    @ColumnInfo(name = "advice_code") val adviceCode: String,
    @ColumnInfo(name = "injury_state_id") val injuryStateId: Long? = null,
    @ColumnInfo(name = "acknowledged_at") val acknowledgedAt: Instant? = null,
    @ColumnInfo(name = "resolved_at") val resolvedAt: Instant? = null,
    @ColumnInfo(name = "note") val note: String? = null,
)
