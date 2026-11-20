package dev.trening.data.db.mapper

import dev.trening.data.db.converter.InjuryCodecs
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.PhaseDecisionEntity
import dev.trening.data.db.entity.SafetyEventEntity
import dev.trening.engine.calendar.formatIsoDate
import dev.trening.engine.calendar.parseIsoDate
import dev.trening.engine.elbow.PainLogEntry
import dev.trening.engine.elbow.PhaseProposal
import dev.trening.engine.elbow.WorstTraining
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PhaseTrigger
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.fromCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.time.Instant

// Mapperi povrede (DB 3.7): entiteti <-> engine modeli (TECH 3.2, `:data/mapper`). Engine modeli nisu entiteti.

/**
 * `phase_decision.evidence_json` (DB 3.7): `{painLogIds, worst, windowStart, trainings, completeness, reason}`.
 * `painLogIds` su id-jevi `pain_log` redova kao tekst (kao u `PhaseProposal.evidence`); `completeness` i `reason` su
 * kratki kodovi (ne slobodan tekst).
 */
@Serializable
data class PhaseEvidence(
    val painLogIds: List<String> = emptyList(),
    val worst: WorstTraining? = null,
    val windowStart: String? = null,
    val trainings: Int = 0,
    val completeness: String? = null,
    val reason: String? = null,
) {
    fun toJson(): String = EngineJson.encodeToString(serializer(), this)

    companion object {
        /** Čita sačuvan JSON blago (nepoznata polja se preskaču, D121). */
        fun fromJson(json: String): PhaseEvidence = EngineStorageJson.decodeFromString(serializer(), json)
    }
}

/** Trenutne L i P faze epizode kao engine ulaz; faza koja nije potvrđena je početna (L0 / P0, PRD D5). */
fun InjuryStateEntity.toElbowPhases(): ElbowPhases =
    ElbowPhases(elbow = currentLPhase ?: ElbowPhase.L0, dips = currentPPhase ?: DipsPhase.P0)

/** Potvrđena odluka kao istorija faza za `proposePhase` (važi od `effective_from`, ukljucivo). */
fun PhaseDecisionEntity.toHistoryEntry(): PhaseHistoryEntry {
    check(status == DecisionStatus.CONFIRMED) { "Samo potvrđena odluka ulazi u istoriju faza (status $status)" }
    val from = requireNotNull(effectiveFrom) { "Potvrđena odluka bez effective_from (id $id)" }
    val date = formatIsoDate(from)
    return when (phaseKind) {
        PhaseKind.L -> PhaseHistoryEntry.Elbow(InjuryCodecs.elbowPhase.decode(toPhase), date)
        PhaseKind.P -> PhaseHistoryEntry.Dips(InjuryCodecs.dipsPhase.decode(toPhase), date)
    }
}

/** Predlog engine-a (`proposePhase`) kao `proposed` odluka epizode; dokazi idu u `evidence_json`. */
@Suppress("LongParameterList")
fun PhaseProposal.toDecisionEntity(
    injuryStateId: Long,
    ruleConfigId: Long,
    engineVersion: String,
    basedOnVersion: Int,
    proposedAt: Instant,
    trigger: PhaseTrigger = PhaseTrigger.PAIN_RULE,
    explanation: String? = null,
    completeness: String? = null,
    reason: String? = null,
): PhaseDecisionEntity =
    PhaseDecisionEntity(
        injuryStateId = injuryStateId,
        phaseKind = kind,
        fromPhase = from,
        toPhase = to,
        decision = decision,
        trigger = trigger,
        status = DecisionStatus.PROPOSED,
        evidenceJson =
            PhaseEvidence(
                painLogIds = evidence,
                worst = worst,
                windowStart = windowStart,
                trainings = trainings,
                completeness = completeness,
                reason = reason,
            ).toJson(),
        explanation = explanation,
        engineVersion = engineVersion,
        ruleConfigId = ruleConfigId,
        basedOnVersion = basedOnVersion,
        proposedAt = proposedAt,
    )

/** Obrnuto od [toDecisionEntity]; `from_phase` mora postojati (predlog nikad nije `pocetna`). */
fun PhaseDecisionEntity.toProposal(): PhaseProposal {
    val parsed = PhaseEvidence.fromJson(evidenceJson)
    return PhaseProposal(
        kind = phaseKind,
        from = requireNotNull(fromPhase) { "Odluka ${decision.code} bez from_phase nije predlog (id $id)" },
        to = toPhase,
        decision = decision,
        evidence = parsed.painLogIds,
        worst = requireNotNull(parsed.worst) { "Dokazi bez najgoreg treninga (id $id)" },
        windowStart = requireNotNull(parsed.windowStart) { "Dokazi bez početka prozora (id $id)" },
        trainings = parsed.trainings,
    )
}

/**
 * Unos bola kao engine ulaz. `planDayId` daje pozivalac (`pain_log` ima `session_id`, a `plan_day` se čita iz
 * sesije); `side` je engine `arm`, `location` je engine `side` (TS imena iz v1). Nepoznat kod vežbe postaje null.
 */
fun PainLogEntity.toEngine(planDayId: String): PainLogEntry =
    PainLogEntry(
        id = id.toString(),
        planDayId = planDayId,
        date = formatIsoDate(referenceDate),
        moment = moment,
        arm = side,
        side = location,
        score = score,
        exerciseCode = exerciseCode?.let { fromCode<ExerciseCode>(it) },
    )

/** Engine unos kao red `pain_log`; polja koja engine ne poznaje (ROM, funkcija, veze, napomena) daje pozivalac. */
@Suppress("LongParameterList")
fun PainLogEntry.toEntity(
    region: BodyRegion,
    now: Instant,
    sessionId: Long? = null,
    readinessLogId: Long? = null,
    injuryStateId: Long? = null,
): PainLogEntity =
    PainLogEntity(
        id = id.toLongOrNull() ?: 0,
        referenceDate = parseIsoDate(date),
        moment = moment,
        region = region,
        side = arm,
        location = side,
        score = score,
        sessionId = sessionId,
        readinessLogId = readinessLogId,
        injuryStateId = injuryStateId,
        exerciseCode = exerciseCode?.code,
        loggedAt = now,
        updatedAt = now,
    )

/** Simptomi hard stop-a (`safety_event.symptoms_json`): JSON niz kodova, neprazan, bez duplikata. */
object SafetySymptoms {
    private val listSerializer = ListSerializer(String.serializer())

    fun encode(symptoms: Collection<SafetySymptom>): String {
        require(symptoms.isNotEmpty()) { "Sigurnosni događaj mora imati bar jedan simptom" }
        return EngineJson.encodeToString(listSerializer, symptoms.distinct().map { it.code })
    }

    /** Nepoznat kod baca `UnknownEnumCodeException` (nikad ne pogađamo simptom). */
    fun decode(json: String): List<SafetySymptom> =
        EngineStorageJson.decodeFromString(listSerializer, json).map(InjuryCodecs.safetySymptom::decode)
}

/** Simptomi događaja kao engine tip. */
fun SafetyEventEntity.symptoms(): List<SafetySymptom> = SafetySymptoms.decode(symptomsJson)
