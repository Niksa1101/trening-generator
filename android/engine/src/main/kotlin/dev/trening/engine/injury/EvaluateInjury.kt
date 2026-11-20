package dev.trening.engine.injury

import dev.trening.engine.rules.RuleConfig
import java.time.LocalDate

/** Dynamic Injury & Rehabilitation Engine (PRD F17, pipeline korak 5). */
fun evaluateInjury(
    input: InjuryInput,
    config: RuleConfig,
    on: LocalDate,
): InjuryOutcome = evaluateInjuryPolicy(input, config, on)
