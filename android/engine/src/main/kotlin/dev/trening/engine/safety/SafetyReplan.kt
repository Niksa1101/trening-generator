@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.safety

import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.elbow.dipsParams
import dev.trening.engine.elbow.elbowParams
import dev.trening.engine.injury.InjuryInput
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.injury.injuryConstraints
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.GeneratedWeek
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.provenance.EngineStamps
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.validation.validatePlan
import dev.trening.engine.week.CyclePlanInput
import dev.trening.engine.week.combinedSafety
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Bezbednosni preracun buducih dana (T079, DB 5.5 korak 3) primenjuje dozvoljene zamene na vazeci raspored,
// a zatim proverava svaki dan od `from` istim validatorom kao `buildWeek`.

/** Ulaz preracuna: sacuvani dani i nedelje vazeceg plana i nova (stroza) ogranicenja. */
@Serializable
data class SafetyReplanInput(
    /** `effective_from` revizije (DB 5.4); raniji dani se ne diraju. */
    val from: LocalDate,
    val days: List<GeneratedDay>,
    val weeks: List<GeneratedWeek>,
    /** Uloga dana po ISO datumu (slot mapper); prenosi se i u reviziju. */
    val roles: Map<String, TrainingDayRole> = emptyMap(),
    /** Ogranicenja koja vaze od [from]: faze lakta, zabrane i korisnicka ogranicenja (bez danasnjeg hard stop-a). */
    val constraints: SafetyConstraints,
    /** Planirani kraj ciklusa (`GeneratedPlan.endDate`); preracun ga ne pomera. */
    val endDate: String,
    val trainingWeeks: Int,
    /** Ulazi početnog plana za ponovni prolaz kroz buildWeek, ako postoje u sačuvanom ciklusu. */
    val source: CyclePlanInput? = null,
    val phaseHistory: List<PhaseHistoryEntry> = emptyList(),
)

/** Revidiran plan od [SafetyReplanInput.from] i izmene validatora (za `plan_adjustment` i provenance). */
data class SafetyReplan(
    val plan: GeneratedPlan,
    val roles: Map<String, TrainingDayRole>,
    val modifications: List<Modification>,
    /** `true` kad se bar jedan dan promenio (faza dana ili doza). */
    val changed: Boolean,
    val stamp: EngineStamp,
)

/**
 * Primeni [SafetyReplanInput.constraints] na dane od `from`: stroža L i P faza važe nezavisno, a validator
 * izbacuje zabranjene vezbe i blokove i spusta plafone (procenat, serije, pauza). Dan bez blokova postaje odmor.
 */
fun replanForSafety(
    input: SafetyReplanInput,
    config: RuleConfig,
    on: LocalDate,
): SafetyReplan {
    val dates = input.days.map { it.date }
    if (dates.size != dates.toSet().size) throw EngineException("invalid_input", "Dan plana se ponavlja")
    val future =
        input.days
            .filter { LocalDate.parse(it.date) >= input.from }
            .sortedBy { it.date }
    val daily =
        future.associate { day ->
            LocalDate.parse(day.date) to
                input.constraints.forStoredPhases(day.elbowPhase, day.dipsPhase, input.phaseHistory, on)
        }
    val rebuilt =
        input.source?.let {
            rebuildSafetyDays(future, it, config, on) { daily.getValue(LocalDate.parse(it.date)) }
        }
    val phased = (rebuilt?.days ?: future).map { it.withPhases(daily.getValue(LocalDate.parse(it.date))) }
    val validationLimits =
        future.associate { day ->
            val date = LocalDate.parse(day.date)
            date to daily.getValue(date).relativeToStoredPhases(day.elbowPhase, day.dipsPhase)
        }
    val validated =
        validatePlan(PlanDraft(phased.map { it.toDraft() }), config, PlanDraft(future.map { it.toDraft() })) {
            validationLimits.getValue(it.date)
        }
    val roles = input.roles.toMutableMap()
    val days =
        validated.draft.days.map { day ->
            val generated = day.toGenerated()
            if (generated.blocks.isEmpty() && generated.dayType != DayType.ODMOR) {
                roles[generated.date] = TrainingDayRole.REST
                generated.copy(dayType = DayType.ODMOR, title = REST_TITLE)
            } else {
                generated
            }
        }
    val validationChanges =
        validated.modifications.map { change ->
            change.copy(
                stage = PipelineStage.INJURY,
                reason = injuryReason(change.reason),
                source = RuleRef(config.id, "injury.safetyReplan"),
            )
        }
    val modifications =
        (rebuilt?.modifications.orEmpty() + validationChanges).mapIndexed { index, change ->
            change.copy(seq = index + 1)
        }
    val weekIndexes = days.map { it.weekIndex }.toSet()
    val stamp = EngineStamps.create(SafetyReplanInput.serializer(), input, config, on)
    return SafetyReplan(
        plan =
            GeneratedPlan(
                engineVersion = ENGINE_VERSION,
                inputsHash = stamp.inputsHash,
                days = days,
                endDate = input.endDate,
                trainingWeeks = input.trainingWeeks,
                weeks = input.weeks.filter { it.weekIndex in weekIndexes },
            ),
        roles = roles.filterKeys { date -> days.any { it.date == date } },
        modifications = modifications,
        changed = days != future,
        stamp = stamp,
    )
}

/** Faza dana je gornja granica i kada nova odluka važi za ceo ciklus. */
fun SafetyConstraints.forStoredPhases(
    elbow: ElbowPhase?,
    dips: DipsPhase?,
    history: List<PhaseHistoryEntry>,
    on: LocalDate,
): SafetyConstraints {
    val l = listOfNotNull(elbowPhase, elbow).minOrNull()
    val p = listOfNotNull(dipsPhase, dips).minOrNull()
    if (l == null && p == null) return this
    val daily = injuryConstraints(InjuryInput(BodyRegion.ELBOW, phaseHistory = history), l, p, emptyList(), on)
    return combinedSafety(this, daily)
}

/** Sačuvana doza već sadrži faktore svoje faze. Preračun se primenjuje samo na razliku. */
fun SafetyConstraints.relativeToStoredPhases(
    elbow: ElbowPhase?,
    dips: DipsPhase?,
): SafetyConstraints {
    val previousL = elbow?.let(::elbowParams)
    val previousRest = listOfNotNull(previousL?.restFactor, dips?.let { dipsParams(it).restFactor }).maxOrNull() ?: 1.0
    return copy(
        phaseCaps =
            phaseCaps.copy(
                pullVolumeFactor =
                    phaseCaps.pullVolumeFactor?.let {
                        (it / (previousL?.volume?.vuca ?: 1.0)).takeIf { ratio ->
                            ratio <
                                1.0
                        }
                    },
                pushVolumeFactor =
                    phaseCaps.pushVolumeFactor?.let {
                        (it / (previousL?.volume?.potisak ?: 1.0)).takeIf { ratio ->
                            ratio <
                                1.0
                        }
                    },
                restFactor = phaseCaps.restFactor?.div(previousRest)?.takeIf { it > 1.0 },
            ),
    )
}

/** Razlozi validatora u jeziku povrede (kao `applySafety` u `buildWeek`). */
private fun injuryReason(reason: ReasonCode): ReasonCode =
    when (reason) {
        ReasonCode.VALIDATOR_FORBIDDEN_IN_HIDDEN_BLOCK -> ReasonCode.INJURY_FORBIDDEN_FAMILY
        ReasonCode.VALIDATOR_CAP_EXCEEDED -> ReasonCode.INJURY_PHASE_CAP
        else -> reason
    }

/** Dan treninga dobija nove faze; dan odmora ih nema. */
private fun GeneratedDay.withPhases(constraints: SafetyConstraints): GeneratedDay =
    if (dayType == DayType.ODMOR) {
        this
    } else {
        copy(
            elbowPhase = constraints.elbowPhase ?: elbowPhase,
            dipsPhase = constraints.dipsPhase ?: dipsPhase,
        )
    }

private fun GeneratedDay.toDraft(): DraftDay =
    DraftDay(
        date = LocalDate.parse(date),
        weekIndex = weekIndex,
        weekKind = weekKind,
        dayType = dayType,
        templateWeek = templateWeek,
        templateDay = templateDay,
        elbowPhase = elbowPhase,
        dipsPhase = dipsPhase,
        blocks = blocks,
        title = title,
        notes = notes,
    )

private fun DraftDay.toGenerated(): GeneratedDay =
    GeneratedDay(
        date = date.toString(),
        weekIndex = weekIndex,
        weekKind = weekKind,
        templateWeek = templateWeek,
        templateDay = templateDay,
        dayType = dayType,
        title = title.orEmpty(),
        elbowPhase = elbowPhase,
        dipsPhase = dipsPhase,
        notes = notes,
        blocks = blocks,
    )

private const val REST_TITLE = "Odmor"
