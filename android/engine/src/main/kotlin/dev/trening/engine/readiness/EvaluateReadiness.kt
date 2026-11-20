package dev.trening.engine.readiness

import dev.trening.engine.rules.RuleConfig
import java.time.LocalDate

/** Readiness & Recovery Engine za jedan dan (PRD F16, pipeline koraci 8-11). STUB: implementira T047. */
fun evaluateReadiness(
    input: ReadinessInput,
    config: RuleConfig,
    on: LocalDate,
): ReadinessOutcome = TODO("T047")
