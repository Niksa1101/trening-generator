package dev.trening.engine.injury

import dev.trening.engine.elbow.PHASE_MIN_DAYS
import dev.trening.engine.elbow.PainRule
import dev.trening.engine.elbow.trainingPains
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.RomStatus
import dev.trening.engine.rules.RuleConfig
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// Kriterijumi za isključivanje lakat režima (T080, PRD F7.1, F7.11, F17, D7). Isključivanje je popuštanje, pa traži
// isto što i napredovanje faze, na vrhu obe skale: L4 i P4 bar dve nedelje, dovoljno treninga sa oba unosa bola
// i stabilnim bolom, pun pokret i funkciju i nijedan sigurnosni signal. Pri nesigurnosti režim ostaje.

/** Kriterijum koji nije ispunjen (redosled je redosled prikaza). */
@Serializable
enum class ElbowExitCriterion {
    /** Lakat režim nije aktivan (pauza, procena ili već isključen). */
    NOT_ACTIVE,
    L_NOT_FINAL,
    P_NOT_FINAL,
    L_TOO_SHORT,
    P_TOO_SHORT,

    /** Premalo treninga sa unosom tokom i sutradan od početka završne faze. */
    NOT_ENOUGH_TRAININGS,

    /** Bol nije bio ≤ 3 tokom i isto ili bolje sutradan na svakom treningu. */
    PAIN_NOT_STABLE,

    /** Funkcija ili pokret nisu poznati kao puni. */
    FUNCTION_UNKNOWN,

    /** Simptom, procena ili predlog nazad/ponovi. */
    SAFETY,
}

@Serializable
data class ElbowExitCheck(
    val unmet: List<ElbowExitCriterion>,
) {
    val met: Boolean get() = unmet.isEmpty()
}

/** Da li se lakat režim sme isključiti na [on] (uz jednu potvrdu korisnika). */
fun elbowExitCheck(
    input: InjuryInput,
    config: RuleConfig,
    on: LocalDate,
): ElbowExitCheck {
    val unmet = linkedSetOf<ElbowExitCriterion>()
    if (input.status != null && input.status != InjuryStatus.ACTIVE) unmet += ElbowExitCriterion.NOT_ACTIVE
    val outcome = evaluateInjury(input, config, on)
    val elbow = outcome.constraints.elbowPhase ?: ElbowPhase.L0
    val dips = outcome.constraints.dipsPhase ?: DipsPhase.P0
    if (elbow != ElbowPhase.L4) unmet += ElbowExitCriterion.L_NOT_FINAL
    if (dips != DipsPhase.P4) unmet += ElbowExitCriterion.P_NOT_FINAL
    val lAnchor = phaseAnchor(input, PhaseKind.L, elbow.code, on)
    val pAnchor = phaseAnchor(input, PhaseKind.P, dips.code, on)
    if (elbow == ElbowPhase.L4 && ChronoUnit.DAYS.between(lAnchor, on) < PHASE_MIN_DAYS) {
        unmet += ElbowExitCriterion.L_TOO_SHORT
    }
    if (dips == DipsPhase.P4 && ChronoUnit.DAYS.between(pAnchor, on) < PHASE_MIN_DAYS) {
        unmet += ElbowExitCriterion.P_TOO_SHORT
    }
    val windowStart = maxOf(lAnchor, pAnchor)
    for (kind in listOf(PhaseKind.L, PhaseKind.P)) {
        val inWindow =
            painLogsFor(input, kind).filter { log ->
                val date = LocalDateIso.parse(log.date)
                !date.isBefore(windowStart) && !date.isAfter(on)
            }
        val trainings = trainingPains(inWindow, kind)
        val complete = trainings.filter { it.during != null && it.nextDay != null }
        if (complete.size < PainRule.MIN_TRAININGS) unmet += ElbowExitCriterion.NOT_ENOUGH_TRAININGS
        val stable =
            trainings.all { pain ->
                val during = pain.during
                val next = pain.nextDay
                during != null && next != null && during <= PainRule.OK_MAX && next <= during
            }
        if (trainings.isNotEmpty() && !stable) unmet += ElbowExitCriterion.PAIN_NOT_STABLE
    }
    if (input.functionLoss != FunctionLoss.NONE || input.rom != RomStatus.FULL) {
        unmet += ElbowExitCriterion.FUNCTION_UNKNOWN
    }
    val adverse = outcome.proposals.any { it.decision != PhaseDecisionKind.NAPRED }
    if (outcome.constraints.actions.isNotEmpty() || input.symptoms.isNotEmpty() || adverse) {
        unmet += ElbowExitCriterion.SAFETY
    }
    return ElbowExitCheck(ElbowExitCriterion.entries.filter { it in unmet })
}
