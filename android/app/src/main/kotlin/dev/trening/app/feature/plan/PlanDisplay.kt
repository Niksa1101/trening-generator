package dev.trening.app.feature.plan

import dev.trening.app.format.Labels
import dev.trening.app.format.Notation
import dev.trening.app.format.ReasonText
import dev.trening.app.format.numLabel
import dev.trening.app.format.pctLabel
import dev.trening.app.format.secLabel
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.mapper.afterDose
import dev.trening.data.db.mapper.beforeDose
import dev.trening.data.db.mapper.provenance
import dev.trening.data.repo.StoredPlanDose
import dev.trening.engine.model.Dose
import dev.trening.engine.model.Modification
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TrainingDayRole

internal fun SessionStatus.planLabel(): String =
    when (this) {
        SessionStatus.PLANNED, SessionStatus.READY -> "Planiran"
        SessionStatus.ADJUSTED -> "Prilagođen"
        SessionStatus.IN_PROGRESS -> "U toku"
        SessionStatus.COMPLETED -> "Završen"
        SessionStatus.PARTIAL -> "Delimično završen"
        SessionStatus.SKIPPED -> "Preskočen"
    }

internal fun TrainingDayRole.planLabel(): String =
    when (this) {
        TrainingDayRole.PERFORMANCE -> "Performanse"
        TrainingDayRole.STRENGTH_CONTROL -> "Snaga i kontrola"
        TrainingDayRole.VOLUME_HYPERTROPHY -> "Volumen za rast mišića"
        TrainingDayRole.VOLUME_ENDURANCE -> "Volumen za izdržljivost"
        TrainingDayRole.DENSITY_TECHNIQUE -> "Gustina i tehnika"
        TrainingDayRole.REST -> "Odmor"
        TrainingDayRole.TEST -> "Test"
    }

internal fun PlanDayEntity.planPhaseLine(): String =
    listOfNotNull(dayRole.planLabel(), elbowPhase?.code, dipsPhase?.code).joinToString(" · ")

internal fun RestKind.planLabel(): String =
    when (this) {
        RestKind.FIKSNA -> "Fiksna pauza"
        RestKind.DO -> "Ograničena pauza"
        RestKind.MINIMALNA -> "Što kraća pauza"
        RestKind.EMOM -> "Pauza do novog intervala"
        RestKind.PO_PONAVLJANJU -> "Pauza po ponavljanju"
        RestKind.ACTIVE_REST -> "Aktivna pauza"
        RestKind.NEMA -> "Bez zadate pauze"
    }

internal data class PlanChange(
    val reason: String,
    val before: Dose?,
    val after: Dose?,
    val explanation: String? = null,
)

private fun Modification.toPlanChange(): PlanChange = PlanChange(ReasonText.of(this), before, after)

private fun PlanAdjustmentEntity.toPlanChange(): PlanChange =
    PlanChange(ReasonText.of(reasonCode), beforeDose(), afterDose(), explanation)

internal fun StoredPlanDose.allChanges(): List<PlanChange> =
    (modifications().map(Modification::toPlanChange) + adjustments.map(PlanAdjustmentEntity::toPlanChange))
        .distinct()

private fun StoredPlanDose.modifications(): List<Modification> = sourceTree?.provenance().orEmpty() + tree.provenance()

internal fun StoredPlanDose.itemChanges(
    block: PlanBlockEntity,
    item: PlanItemEntity,
): List<PlanChange> {
    val pipeline =
        modifications().filter { change ->
            val target = change.target
            (target.blockIndex == null || target.blockIndex == block.position) &&
                (target.itemIndex == null || target.itemIndex == item.position) &&
                (target.exercise == null || target.exercise?.code in listOf(item.exerciseCode, item.substitutedFrom))
        }
    val logged =
        adjustments.filter { change ->
            (change.planBlockId == null || change.planBlockId in listOf(block.id, block.sourceBlockId)) &&
                (change.planItemId == null || change.planItemId in listOf(item.id, item.sourceItemId))
        }
    return (pipeline.map(Modification::toPlanChange) + logged.map(PlanAdjustmentEntity::toPlanChange)).distinct()
}

internal fun Dose.planLabel(): String =
    listOfNotNull(
        exercise?.let(Labels::exercise),
        sets?.let { "Serije $it" },
        reps?.let { "Ponavljanja $it" },
        repsScheme?.let(Notation::scheme),
        durationSec?.let { "Trajanje ${secLabel(it)}" },
        pct?.let(::pctLabel),
        restSec?.let { "Pauza ${secLabel(it)}" },
        rir?.let { "RIR $it" },
        loadG?.let { "${numLabel(it / 1000.0)} kg" },
        supportHeightCm?.let { "$it cm" },
    ).joinToString(" · ").ifEmpty { "—" }
