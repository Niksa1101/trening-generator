package dev.trening.data.db.mapper

import dev.trening.data.db.entity.AccessoryProgressEntity
import dev.trening.data.db.entity.SpecializationTargetEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.fromCode
import dev.trening.engine.specialization.AccessoryProgress
import dev.trening.engine.specialization.SpecializationTarget
import java.time.Instant
import java.time.LocalDate

// Mapperi specijalizacije (DB 3.9): entiteti <-> engine modeli (`specialization/`).

fun SpecializationTargetEntity.toEngine(): SpecializationTarget =
    SpecializationTarget(muscle = muscleGroup, priority = priority)

/** Nov aktivan red prioriteta; stari red iste grupe pozivalac deaktivira u istoj transakciji (`InjuryDao`). */
fun SpecializationTarget.toEntity(
    source: ChangeSource,
    activatedAt: Instant,
    note: String? = null,
): SpecializationTargetEntity =
    SpecializationTargetEntity(
        muscleGroup = muscle,
        priority = priority,
        source = source,
        activatedAt = activatedAt,
        note = note,
    )

/**
 * Kontekst upisa koji dopunjuje preskripciju engine-a (DB §3.9). Opseg ponavljanja je `targetReps..reps`.
 * Polja preskripcije iz konteksta služe kao podrazumevane vrednosti za starije pozivaoce.
 */
data class AccessoryEntityContext(
    val repMin: Int,
    val targetRirMin: Int,
    val targetRirMax: Int,
    val exposuresPerWeek: Int,
    val reasonCode: ReasonCode,
    val source: ChangeSource,
    val effectiveFrom: LocalDate,
    val engineVersion: String,
    val ruleConfigId: Long,
    val proposedAt: Instant,
    val variantCode: String = "std",
    val status: DecisionStatus = DecisionStatus.PROPOSED,
    val unilateral: Boolean = false,
    val bandLabel: String? = null,
    val restSec: Int? = null,
    val tempo: String? = null,
    val sourceSessionId: Long? = null,
    val previousRevisionId: Long? = null,
    val explanation: String? = null,
)

/** Preskripcija kao engine ulaz; nepoznat kod vežbe baca izuzetak (nikad ne pogađamo vežbu). */
fun AccessoryProgressEntity.toEngine(): AccessoryProgress =
    AccessoryProgress(
        exercise = requireNotNull(fromCode<ExerciseCode>(exerciseCode)) { "Nepoznata vežba '$exerciseCode'" },
        state = state,
        sets = sets,
        reps = repMax,
        targetReps = repMin,
        variantCode = variantCode,
        band = bandLabel,
        unilateral = unilateral,
        tempo = tempo,
        loadG = loadG,
        supportHeightCm = supportHeightCm,
    )

/** Engine preskripcija kao red; `sets` i `reps` moraju biti zadati (red ih ne dozvoljava kao NULL). */
fun AccessoryProgress.toEntity(context: AccessoryEntityContext): AccessoryProgressEntity {
    val sets = requireNotNull(sets) { "Preskripcija ${exercise.code} bez broja serija" }
    val reps = requireNotNull(reps) { "Preskripcija ${exercise.code} bez ponavljanja" }
    return AccessoryProgressEntity(
        exerciseCode = exercise.code,
        variantCode = variantCode ?: context.variantCode,
        status = context.status,
        state = state,
        loadG = loadG,
        supportHeightCm = supportHeightCm,
        bandLabel = band ?: context.bandLabel,
        unilateral = unilateral ?: context.unilateral,
        sets = sets,
        repMin = targetReps ?: context.repMin,
        repMax = reps,
        targetRirMin = context.targetRirMin,
        targetRirMax = context.targetRirMax,
        restSec = context.restSec,
        tempo = tempo ?: context.tempo,
        exposuresPerWeek = context.exposuresPerWeek,
        reasonCode = context.reasonCode,
        source = context.source,
        sourceSessionId = context.sourceSessionId,
        previousRevisionId = context.previousRevisionId,
        effectiveFrom = context.effectiveFrom,
        explanation = context.explanation,
        engineVersion = context.engineVersion,
        ruleConfigId = context.ruleConfigId,
        proposedAt = context.proposedAt,
    )
}

/** Dimenzija koju skok progresije sme da promeni (DB 3.9: samo jednu po reviziji). */
enum class AccessoryDimension { LOAD, SUPPORT_HEIGHT, SETS }

/** Dimenzije u kojima se ova revizija razlikuje od prethodne. */
fun AccessoryProgressEntity.changedDimensions(previous: AccessoryProgressEntity): Set<AccessoryDimension> =
    buildSet {
        if (loadG != previous.loadG) add(AccessoryDimension.LOAD)
        if (supportHeightCm != previous.supportHeightCm) add(AccessoryDimension.SUPPORT_HEIGHT)
        if (sets != previous.sets) add(AccessoryDimension.SETS)
    }

/** Skok menja najviše jednu dimenziju u odnosu na prethodnu reviziju (provera aplikacije i engine-a, DB 3.9). */
fun AccessoryProgressEntity.isSingleDimensionJump(previous: AccessoryProgressEntity): Boolean =
    changedDimensions(previous).size <= 1
