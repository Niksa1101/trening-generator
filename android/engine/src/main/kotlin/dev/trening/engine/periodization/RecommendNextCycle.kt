package dev.trening.engine.periodization

import dev.trening.engine.rules.RuleConfig
import java.time.LocalDate

/** Deterministicki izbor sledeceg challenga (PRD F14.3, TECH 4.4). STUB: implementira T042. */
fun recommendNextCycle(
    input: NextCycleInput,
    config: RuleConfig,
    on: LocalDate,
): CycleRecommendation = TODO("T042")
