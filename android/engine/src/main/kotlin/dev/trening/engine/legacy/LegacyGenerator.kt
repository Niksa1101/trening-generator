package dev.trening.engine.legacy

import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.PhaseHistoryEntry
import java.time.LocalDate

// Legacy generator ciklusa (TS 1.1.0 `generate.ts`, golden i paritet). STUB: implementira T068.

/** Ceo ciklus iz ulaza (TS `generateCycle`). */
fun generateCycle(input: CycleInput): GeneratedPlan = TODO("T068")

/** Preracun od `fromDate` (ukljucivo) uz potvrdjene promene faza (TS `recomputeFrom`). */
fun recomputeFrom(
    input: CycleInput,
    fromDate: LocalDate,
    history: List<PhaseHistoryEntry>,
): GeneratedPlan = TODO("T068")
