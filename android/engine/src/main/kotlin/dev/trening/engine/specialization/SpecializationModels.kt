@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.specialization

import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.AccessoryState
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.SpecPriority
import dev.trening.engine.model.WeekDraft
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Ugovor `applySpecialization` (PRD F20). T049/T050 ga implementiraju i smeju da dodaju polja.

/** Ciljana misicna grupa i prioritet (DB `specialization_target`). */
@Serializable
data class SpecializationTarget(
    val muscle: MuscleGroup,
    val priority: SpecPriority,
)

/** Stanje double progression-a jedne dodatne vezbe (DB `accessory_progress`). */
@Serializable
data class AccessoryProgress(
    val exercise: ExerciseCode,
    val state: AccessoryState,
    val sets: Int? = null,
    /** Gornja granica opsega ponavljanja. */
    val reps: Int? = null,
    /** Opterecenje u gramima (DB `load_g`), samo za vezbe sa spoljasnjim teretom. */
    val loadG: Int? = null,
    /** Visina oslonca u cm (DB `support_height_cm`), samo za vezbe sa osloncem. */
    val supportHeightCm: Int? = null,
    /** Sledeća preskripcija po seriji; odgovara donjoj granici trenutnog opsega u bazi. */
    val targetReps: Int? = null,
    val variantCode: String? = null,
    val tempo: String? = null,
    val band: String? = null,
    val unilateral: Boolean? = null,
)

@Serializable
data class SpecializationInput(
    val goal: Goal,
    val targets: List<SpecializationTarget> = emptyList(),
    val equipment: List<EquipmentKind> = emptyList(),
    val accessories: List<AccessoryProgress> = emptyList(),
    val elbowMode: Boolean = false,
    val safety: SafetyConstraints? = null,
    /** Optional secondary days with enough recovery after their scheduled work. */
    val extraRecoveryDays: List<LocalDate> = emptyList(),
    val lateralRaise: LateralRaiseWeekInput? = null,
    val supportHeightsCm: List<Int>? = null,
)

/** Izmenjen nacrt; izostavljene vezbe imaju svoju `Modification` sa razlogom (npr. `spec_no_budget`). */
@Serializable
data class SpecializationOutcome(
    val draft: WeekDraft,
    val modifications: List<Modification> = emptyList(),
)
