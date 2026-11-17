package dev.trening.engine

import dev.trening.engine.calendar.formatIsoDate
import dev.trening.engine.elbow.PainLogEntry
import dev.trening.engine.elbow.PhaseProposal
import dev.trening.engine.elbow.ProposeOptions
import dev.trening.engine.injury.InjuryInput
import dev.trening.engine.injury.InjuryOutcome
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.TestWeekInput
import dev.trening.engine.model.TestWeekPlan
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.periodization.CycleRecommendation
import dev.trening.engine.periodization.MacrocycleInput
import dev.trening.engine.periodization.MacrocyclePlan
import dev.trening.engine.periodization.NextCycleInput
import dev.trening.engine.readiness.ReadinessInput
import dev.trening.engine.readiness.ReadinessOutcome
import dev.trening.engine.readiness.RetestInput
import dev.trening.engine.readiness.RetestOutcome
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.specialization.SpecializationInput
import dev.trening.engine.specialization.SpecializationOutcome
import dev.trening.engine.state.Event
import dev.trening.engine.state.GuardContext
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import dev.trening.engine.state.TransitionResult
import dev.trening.engine.today.NextAction
import dev.trening.engine.today.TodaySnapshot
import dev.trening.engine.trainingmax.TestResolution
import dev.trening.engine.trainingmax.TestResolutionInput
import dev.trening.engine.validation.ValidationOutcome
import dev.trening.engine.week.WeekInput
import dev.trening.engine.week.WeekPlan
import java.time.LocalDate
import dev.trening.engine.elbow.proposePhase as proposePhaseImpl
import dev.trening.engine.injury.evaluateInjury as evaluateInjuryImpl
import dev.trening.engine.legacy.generateCycle as generateCycleImpl
import dev.trening.engine.legacy.generateTestWeek as generateTestWeekImpl
import dev.trening.engine.legacy.recomputeFrom as recomputeFromImpl
import dev.trening.engine.periodization.buildMacrocycle as buildMacrocycleImpl
import dev.trening.engine.periodization.recommendNextCycle as recommendNextCycleImpl
import dev.trening.engine.readiness.evaluateReadiness as evaluateReadinessImpl
import dev.trening.engine.readiness.evaluateRetestReadiness as evaluateRetestReadinessImpl
import dev.trening.engine.specialization.applySpecialization as applySpecializationImpl
import dev.trening.engine.state.transition as transitionImpl
import dev.trening.engine.today.resolveNextAction as resolveNextActionImpl
import dev.trening.engine.trainingmax.resolveTests as resolveTestsImpl
import dev.trening.engine.validation.validatePlan as validatePlanImpl
import dev.trening.engine.week.buildWeek as buildWeekImpl

/**
 * Javni API engine-a (TECH 4.4, PRD F21.3). Sve funkcije su ciste: eksplicitan ulaz, efektivna konfiguracija
 * pravila (`RuleOverrides.applyTo(RuleConfigs.get(id))`) i datum procene; bez I/O-a, sata i slucajnosti.
 *
 * Fasadu pise samo T009 (D105): svaka funkcija delegira na funkciju svog paketa, a tiketi menjaju samo taj paket.
 */
object Engine {
    // v2 (PRD F21.3)

    fun buildMacrocycle(
        input: MacrocycleInput,
        config: RuleConfig,
        on: LocalDate,
    ): MacrocyclePlan = buildMacrocycleImpl(input, config, on)

    fun recommendNextCycle(
        input: NextCycleInput,
        config: RuleConfig,
        on: LocalDate,
    ): CycleRecommendation = recommendNextCycleImpl(input, config, on)

    fun resolveTests(
        input: TestResolutionInput,
        config: RuleConfig,
        on: LocalDate,
    ): TestResolution = resolveTestsImpl(input, config, on)

    fun buildWeek(
        input: WeekInput,
        config: RuleConfig,
        on: LocalDate,
    ): WeekPlan = buildWeekImpl(input, config, on)

    fun evaluateReadiness(
        input: ReadinessInput,
        config: RuleConfig,
        on: LocalDate,
    ): ReadinessOutcome = evaluateReadinessImpl(input, config, on)

    fun evaluateInjury(
        input: InjuryInput,
        config: RuleConfig,
        on: LocalDate,
    ): InjuryOutcome = evaluateInjuryImpl(input, config, on)

    fun applySpecialization(
        draft: WeekDraft,
        input: SpecializationInput,
        config: RuleConfig,
    ): SpecializationOutcome = applySpecializationImpl(draft, input, config)

    fun evaluateRetestReadiness(
        input: RetestInput,
        config: RuleConfig,
        on: LocalDate,
    ): RetestOutcome = evaluateRetestReadinessImpl(input, config, on)

    fun validatePlan(
        draft: PlanDraft,
        constraints: SafetyConstraints,
        config: RuleConfig,
    ): ValidationOutcome = validatePlanImpl(draft, constraints, config)

    // legacy (TS 1.1.0, golden i paritet)

    fun generateCycle(input: CycleInput): GeneratedPlan = generateCycleImpl(input)

    fun recomputeFrom(
        input: CycleInput,
        fromDate: LocalDate,
        history: List<PhaseHistoryEntry>,
    ): GeneratedPlan = recomputeFromImpl(input, fromDate, history)

    fun generateTestWeek(input: TestWeekInput): TestWeekPlan = generateTestWeekImpl(input)

    // pomocno (cisto)

    /** TECH 4.4 + `options` (pocetak ciklusa), koje TS `proposePhase` trazi za prozor bez potvrdjene promene. */
    fun proposePhase(
        painLogs: List<PainLogEntry>,
        history: List<PhaseHistoryEntry>,
        on: LocalDate,
        options: ProposeOptions,
    ): List<PhaseProposal> = proposePhaseImpl(painLogs, history, formatIsoDate(on), options)

    fun transition(
        machine: Machine,
        state: State,
        event: Event,
        guards: GuardContext,
    ): TransitionResult = transitionImpl(machine, state, event, guards)

    fun resolveNextAction(
        snapshot: TodaySnapshot,
        on: LocalDate,
    ): NextAction = resolveNextActionImpl(snapshot, on)
}
