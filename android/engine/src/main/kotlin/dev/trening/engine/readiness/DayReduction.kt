package dev.trening.engine.readiness

import dev.trening.engine.injury.InjuryInput
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.injury.injuryConstraints
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RuleRef
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.validation.validatePlan

/** Dan posle dodatnog smanjenja koje je korisnik tražio, sa izmenama (`ReasonCode.USER_REDUCE`). */
data class DayReduction(
    val adjustedDay: DraftDay,
    val modifications: List<Modification>,
)

/**
 * Dodatno smanjenje današnjeg dana na zahtev korisnika (PRD F16.2: "korisnik može dodatno smanjiti, ali ne može
 * prekoračiti sigurnosni plafon"). Isto smanjenje kao kod žute spremnosti (sredina raspona 15-25%, bez dodirivanja
 * odmora i gustine), ali sa razlogom `USER_REDUCE` i izvorom `USER`. Rezultat prolazi završni validator sa [day] kao
 * referencom za relativne plafone, pa nijedna doza ne može da poraste iznad trenutne. Kad nema šta da se smanji,
 * vraća se isti dan bez izmena.
 */
fun reduceDayByUser(
    day: DraftDay,
    config: RuleConfig,
): DayReduction {
    val reduced = reduceDay(day, config)
    if (reduced.days.singleOrNull() == day) return DayReduction(day, emptyList())
    val changes =
        reduced.modifications.map {
            it.copy(
                stage = PipelineStage.READINESS,
                reason = ReasonCode.USER_REDUCE,
                source = RuleRef(config.id, "readiness.userReduce"),
                changeSource = ChangeSource.USER,
            )
        }
    val validated = validatePlan(PlanDraft(reduced.days, changes), dayConstraints(day), config, PlanDraft(listOf(day)))
    return DayReduction(validated.draft.days.single(), validated.draft.modifications)
}

private fun dayConstraints(day: DraftDay): SafetyConstraints {
    if (day.elbowPhase == null && day.dipsPhase == null) return SafetyConstraints()
    return injuryConstraints(InjuryInput(BodyRegion.ELBOW), day.elbowPhase, day.dipsPhase, emptyList(), day.date)
}
