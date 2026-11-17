package dev.trening.data.db.mapper

import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.periodization.MacrocyclePlan
import dev.trening.engine.periodization.PlannedCycle
import dev.trening.engine.templates.TemplateMetas
import kotlinx.serialization.builtins.ListSerializer
import java.time.Instant

// T031 (DB 3.2-3.3): mapperi engine <-> entiteti makrociklusa. Engine modeli nisu Room entiteti (TECH 5).

private val plannedCyclesSerializer = ListSerializer(PlannedCycle.serializer())

/** `planned_cycles_json`: serijalizovana `List<PlannedCycle>` (isti oblik kao engine izlaz, bez gubitka polja). */
fun List<PlannedCycle>.toPlannedCyclesJson(): String = EngineJson.encodeToString(plannedCyclesSerializer, this)

/** Čita `planned_cycles_json`; nepoznata polja novije verzije engine-a se preskaču (`EngineStorageJson`). */
fun decodePlannedCycles(json: String): List<PlannedCycle> =
    EngineStorageJson.decodeFromString(plannedCyclesSerializer, json)

/**
 * Okvirni ciklus `proposed` (DB 3.2: okvirni ciklusi iz revizije se materijalizuju kao `cycle` redovi).
 * `template_id` se izvodi iz verzije šablona; markeri iz statusa.
 */
fun PlannedCycle.toCycleEntity(
    macrocycleId: Long,
    macrocycleRevisionId: Long,
    createdAt: Instant,
    previousCycleId: Long? = null,
    status: CycleStatus = CycleStatus.PROPOSED,
): CycleEntity {
    val meta = TemplateMetas.byVersion(templateVersion)
    return CycleEntity(
        macrocycleId = macrocycleId,
        macrocycleRevisionId = macrocycleRevisionId,
        sequenceNo = ordinal,
        goal = goal,
        templateId = meta.templateId,
        templateVersion = templateVersion,
        status = status,
        developmentWeeks = developmentWeeks,
        plannedStartDate = startDate,
        plannedEndDate = endDate,
        planMarker = EntityMarkers.planCycle(status),
        activeMarker = EntityMarkers.activeCycle(status),
        previousCycleId = previousCycleId,
        createdAt = createdAt,
    )
}

/** Okvirni ciklus iz reda `cycle`; polja koja baza ne čuva po koloni (prelaz, lakat deload...) dolaze iz revizije. */
fun CycleEntity.toPlannedCycle(revision: MacrocycleRevisionEntity): PlannedCycle? =
    decodePlannedCycles(revision.plannedCyclesJson).firstOrNull { it.ordinal == sequenceNo }

/** Prioriteti potvrđeni u reviziji, svi ciljevi u redosledu `Goal`. */
fun MacrocycleRevisionEntity.priorities(): Map<Goal, Int> =
    mapOf(
        Goal.MAX to priorityMaxPct,
        Goal.IZDRZLJIVOST to priorityIzdrzljivostPct,
        Goal.IZGLED to priorityIzgledPct,
    )

/**
 * Predlog `buildMacrocycle` kao red `macrocycle_revision` (`proposed`, otvoren marker). Planirani kraj je kraj
 * poslednjeg ciklusa; pečat engine-a daje `engine_version` i `inputs_hash`.
 */
fun MacrocyclePlan.toRevisionEntity(
    macrocycleId: Long,
    revisionNo: Int,
    reasonCode: ReasonCode,
    source: ChangeSource,
    ruleConfigId: Long,
    horizonWeeks: Int,
    explanation: String,
    inputsJson: String,
    basedOnVersion: Int,
    proposedAt: Instant,
    deficitJson: String = "{}",
): MacrocycleRevisionEntity =
    MacrocycleRevisionEntity(
        macrocycleId = macrocycleId,
        revisionNo = revisionNo,
        status = DecisionStatus.PROPOSED,
        reasonCode = reasonCode,
        source = source,
        priorityMaxPct = priorities[Goal.MAX] ?: 0,
        priorityIzdrzljivostPct = priorities[Goal.IZDRZLJIVOST] ?: 0,
        priorityIzgledPct = priorities[Goal.IZGLED] ?: 0,
        horizonWeeks = horizonWeeks,
        plannedEndDate = cycles.last().endDate,
        plannedCyclesJson = cycles.toPlannedCyclesJson(),
        deficitJson = deficitJson,
        explanation = explanation,
        engineVersion = stamp.engineVersion,
        ruleConfigId = ruleConfigId,
        inputsJson = inputsJson,
        inputsHash = stamp.inputsHash,
        basedOnVersion = basedOnVersion,
        openMarker = EntityMarkers.openProposal(DecisionStatus.PROPOSED),
        proposedAt = proposedAt,
    )
