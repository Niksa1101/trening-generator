package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.TmReason
import java.time.Instant
import java.time.LocalDate

// T031 (DB 3.4): sve kolone; provere su u `MacrocycleConstraints`, enum konverteri u `MacrocycleConverters`.

/** Jedna test (ili retest) nedelja. Retest ciklusa N je početna baterija ciklusa N+1 (bez kopije). */
@Entity(
    tableName = "test_battery",
    foreignKeys = [
        ForeignKey(
            entity = CycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycle_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index(value = ["cycle_id", "kind"])],
)
data class TestBatteryEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "cycle_id") val cycleId: Long,
    @ColumnInfo(name = "kind") val kind: TestBatteryKind,
    @ColumnInfo(name = "status", defaultValue = "'planned'") val status: TestBatteryStatus = TestBatteryStatus.PLANNED,
    @ColumnInfo(name = "start_date") val startDate: LocalDate,
    @ColumnInfo(name = "end_date") val endDate: LocalDate,
    /** Ishod spremnosti za retest (F18.2). */
    @ColumnInfo(name = "readiness_outcome") val readinessOutcome: RetestReadiness? = null,
    @ColumnInfo(name = "readiness_evaluated_at") val readinessEvaluatedAt: Instant? = null,
    /** Dinamička lista testova (F19.1) iz `resolveTests`; JSON niz kodova. */
    @ColumnInfo(name = "required_codes_json", defaultValue = "'[]'") val requiredCodesJson: String = "[]",
    /** `status = 'locked'` ⇔ `locked_at IS NOT NULL` (trigger `chk_test_battery_locked_at`). */
    @ColumnInfo(name = "locked_at") val lockedAt: Instant? = null,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)

/** Neizmenjiv test zapis (posle zaključavanja baterije). */
@Entity(
    tableName = "test_observation",
    foreignKeys = [
        ForeignKey(
            entity = TestBatteryEntity::class,
            parentColumns = ["id"],
            childColumns = ["battery_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = PlanBlockEntity::class,
            parentColumns = ["id"],
            childColumns = ["plan_block_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = TestObservationEntity::class,
            parentColumns = ["id"],
            childColumns = ["reference_observation_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["battery_id", "test_code"], unique = true),
        Index(value = ["test_code", "observed_at"]),
        Index(value = ["conditions_hash"]),
        Index(value = ["session_id"]),
        Index(value = ["plan_block_id"]),
        Index(value = ["reference_observation_id"]),
    ],
)
data class TestObservationEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "battery_id") val batteryId: Long,
    /** Dan testa (sesija). */
    @ColumnInfo(name = "session_id") val sessionId: Long? = null,
    /** Test blok snapshot-a. */
    @ColumnInfo(name = "plan_block_id") val planBlockId: Long? = null,
    /** Prethodni zapis sa kojim se poredi. */
    @ColumnInfo(name = "reference_observation_id") val referenceObservationId: Long? = null,
    @ColumnInfo(name = "test_code") val testCode: TestCode,
    /** Protokol iz engine-a. */
    @ColumnInfo(name = "protocol_code") val protocolCode: String,
    @ColumnInfo(name = "protocol_version") val protocolVersion: Int,
    /** Varijanta vežbe. */
    @ColumnInfo(name = "exercise_code") val exerciseCode: String,
    @ColumnInfo(name = "method") val method: TestProtocol,
    @ColumnInfo(name = "result_status") val resultStatus: TestResultStatus,
    /** Pravilna ponavljanja (B i BUR = za 60 s); 0-500. */
    @ColumnInfo(name = "observed_reps") val observedReps: Int? = null,
    /** Beep nivo (0-100); nivo ostaje nivo, bez RIR-a. */
    @ColumnInfo(name = "observed_level") val observedLevel: Int? = null,
    @ColumnInfo(name = "reported_rir") val reportedRir: Int? = null,
    /** `observed_reps + reported_rir` iz engine-a; nije PR. */
    @ColumnInfo(name = "estimated_max") val estimatedMax: Int? = null,
    @ColumnInfo(name = "band_label") val bandLabel: String? = null,
    @ColumnInfo(name = "support_height_cm") val supportHeightCm: Int? = null,
    /** Npr. `30X0`. */
    @ColumnInfo(name = "tempo") val tempo: String? = null,
    @ColumnInfo(name = "body_mass_g") val bodyMassG: Int? = null,
    /** Kanonski ključ uslova (protokol, verzija, vežba, hvat, tempo, guma, visina, pauza, metod) iz engine-a. */
    @ColumnInfo(name = "conditions_hash") val conditionsHash: String,
    @ColumnInfo(name = "comparability", defaultValue = "'unknown'")
    val comparability: TestComparability = TestComparability.UNKNOWN,
    @ColumnInfo(name = "deferred_reason_code") val deferredReasonCode: ReasonCode? = null,
    @ColumnInfo(name = "note") val note: String? = null,
    @ColumnInfo(name = "observed_at") val observedAt: Instant? = null,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
)

/** Konzervativna, verzionisana baza za plan; jedan otvoren predlog po bazi (`open_marker`). */
@Entity(
    tableName = "training_max_revision",
    foreignKeys = [
        ForeignKey(
            entity = TestObservationEntity::class,
            parentColumns = ["id"],
            childColumns = ["source_observation_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = TrainingMaxRevisionEntity::class,
            parentColumns = ["id"],
            childColumns = ["previous_revision_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = CycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycle_id"],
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
        Index(value = ["base_code", "open_marker"], unique = true),
        Index(value = ["base_code", "status", "effective_from"]),
        Index(value = ["source_observation_id"]),
        Index(value = ["previous_revision_id"]),
        Index(value = ["cycle_id"]),
        Index(value = ["rule_config_id"]),
    ],
)
data class TrainingMaxRevisionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "base_code") val baseCode: TestCode,
    /** Beep: nivo; ostalo: ponavljanja (0-500). */
    @ColumnInfo(name = "value") val value: Int,
    @ColumnInfo(name = "status", defaultValue = "'proposed'") val status: DecisionStatus = DecisionStatus.PROPOSED,
    @ColumnInfo(name = "reason") val reason: TmReason,
    @ColumnInfo(name = "source") val source: ChangeSource,
    @ColumnInfo(name = "source_observation_id") val sourceObservationId: Long? = null,
    /** Izvedeno (F2.5): npr. `Z` za `N`. */
    @ColumnInfo(name = "derived_from_code") val derivedFromCode: TestCode? = null,
    /** Npr. 8000 za `N = ceil(0.8 * Z)`. */
    @ColumnInfo(name = "factor_bp") val factorBp: Int? = null,
    /** Dodatni faktor u režimu povrede. */
    @ColumnInfo(name = "conservative_factor_bp") val conservativeFactorBp: Int? = null,
    @ColumnInfo(name = "band_label") val bandLabel: String? = null,
    @ColumnInfo(name = "previous_revision_id") val previousRevisionId: Long? = null,
    @ColumnInfo(name = "cycle_id") val cycleId: Long? = null,
    @ColumnInfo(name = "effective_from") val effectiveFrom: LocalDate,
    @ColumnInfo(name = "explanation") val explanation: String? = null,
    @ColumnInfo(name = "engine_version") val engineVersion: String,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long,
    /** 1 ⇔ status `proposed` (trigger `chk_training_max_revision_marker`). */
    @ColumnInfo(name = "open_marker", defaultValue = "1") val openMarker: Int? = EntityMarkers.ONE,
    @ColumnInfo(name = "proposed_at") val proposedAt: Instant,
    @ColumnInfo(name = "decided_at") val decidedAt: Instant? = null,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)
