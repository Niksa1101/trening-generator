package dev.trening.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.trening.engine.model.AccessoryState
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SpecPriority
import java.time.Instant
import java.time.LocalDate

// T033 (DB 3.9): specijalizacija i accessories. Provere su u InjuryConstraints, konverteri u InjuryConverters.

/** Prioritet mišićne grupe (F20.1); jedan aktivan po grupi (`active_marker`), istorija ostaje. */
@Entity(
    tableName = "specialization_target",
    indices = [Index(value = ["muscle_group", "active_marker"], unique = true)],
)
data class SpecializationTargetEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "muscle_group") val muscleGroup: MuscleGroup,
    @ColumnInfo(name = "priority") val priority: SpecPriority,
    /** `engine` za podrazumevani profil (`chest_upper` i `delt_side` = `high`, prepopunjeno u wizardu). */
    @ColumnInfo(name = "source") val source: ChangeSource,
    /** 1 ⇔ `deactivated_at` je NULL (DB 1.6); promena prioriteta = nov red, stari dobija NULL. */
    @ColumnInfo(name = "active_marker", defaultValue = "1") val activeMarker: Int? = 1,
    @ColumnInfo(name = "activated_at") val activatedAt: Instant,
    @ColumnInfo(name = "deactivated_at") val deactivatedAt: Instant? = null,
    @ColumnInfo(name = "note") val note: String? = null,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)

/** Preskripcija dodatne vežbe i double progression (F20.3); jedan otvoren predlog po vežbi i varijanti. */
@Entity(
    tableName = "accessory_progress",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["source_session_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = AccessoryProgressEntity::class,
            parentColumns = ["id"],
            childColumns = ["previous_revision_id"],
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
        Index(value = ["exercise_code", "variant_code", "open_marker"], unique = true),
        Index(value = ["exercise_code", "variant_code", "status", "effective_from"]),
        Index(value = ["source_session_id"]),
        Index(value = ["previous_revision_id"]),
        Index(value = ["rule_config_id"]),
    ],
)
data class AccessoryProgressEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    /** Kod vežbe kao tekst (npr. `decline_sklek`, `odrucenje_bucicama`). */
    @ColumnInfo(name = "exercise_code") val exerciseCode: String,
    @ColumnInfo(name = "variant_code", defaultValue = "'std'") val variantCode: String = "std",
    @ColumnInfo(name = "status", defaultValue = "'proposed'") val status: DecisionStatus = DecisionStatus.PROPOSED,
    @ColumnInfo(name = "state") val state: AccessoryState,
    /** Gramovi po bučici, iz dostupnih težina. */
    @ColumnInfo(name = "load_g") val loadG: Int? = null,
    @ColumnInfo(name = "support_height_cm") val supportHeightCm: Int? = null,
    @ColumnInfo(name = "band_label") val bandLabel: String? = null,
    @ColumnInfo(name = "unilateral", defaultValue = "0") val unilateral: Boolean = false,
    /** 0 = privremeno izostavljeno. */
    @ColumnInfo(name = "sets") val sets: Int,
    @ColumnInfo(name = "rep_min") val repMin: Int,
    @ColumnInfo(name = "rep_max") val repMax: Int,
    @ColumnInfo(name = "target_rir_min") val targetRirMin: Int,
    @ColumnInfo(name = "target_rir_max") val targetRirMax: Int,
    @ColumnInfo(name = "rest_sec") val restSec: Int? = null,
    @ColumnInfo(name = "tempo") val tempo: String? = null,
    @ColumnInfo(name = "exposures_per_week") val exposuresPerWeek: Int,
    @ColumnInfo(name = "reason_code") val reasonCode: ReasonCode,
    @ColumnInfo(name = "source") val source: ChangeSource,
    @ColumnInfo(name = "source_session_id") val sourceSessionId: Long? = null,
    @ColumnInfo(name = "previous_revision_id") val previousRevisionId: Long? = null,
    @ColumnInfo(name = "effective_from") val effectiveFrom: LocalDate,
    @ColumnInfo(name = "explanation") val explanation: String? = null,
    @ColumnInfo(name = "engine_version") val engineVersion: String,
    @ColumnInfo(name = "rule_config_id") val ruleConfigId: Long,
    /** 1 ⇔ status `proposed` (DB 1.6); inače NULL. */
    @ColumnInfo(name = "open_marker", defaultValue = "1")
    val openMarker: Int? = if (status == DecisionStatus.PROPOSED) 1 else null,
    @ColumnInfo(name = "proposed_at") val proposedAt: Instant,
    @ColumnInfo(name = "decided_at") val decidedAt: Instant? = null,
    @ColumnInfo(name = "version", defaultValue = "1") val version: Int = 1,
)
