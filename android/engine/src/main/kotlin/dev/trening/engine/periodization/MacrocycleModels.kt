@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.periodization

import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.Goal
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.Schedule
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Ugovor `buildMacrocycle` (PRD F13.2-F14.2). Stub (T009); T027 ga implementira i sme da doda polja.

/** Ulaz Macrocycle Builder-a (wizard korak `proposal`). */
@Serializable
data class MacrocycleInput(
    /** Prvi dan prve test nedelje (podrazumevano sledeci ponedeljak, bira app). */
    val startDate: LocalDate,
    /** Horizont u nedeljama: 12, 26 ili 52 (PRD F13.3). */
    val horizonWeeks: Int,
    /** Prioriteti ciljeva u procentima (zbir 100, largest-remainder). */
    val priorities: Map<Goal, Int>,
    /** Cilj koji je korisnik oznacio kao najvazniji (tie-break kad su svi odgovori 0). */
    val mostImportant: Goal? = null,
    val elbowMode: Boolean,
    val schedule: Schedule,
)

/** Jedan planirani ciklus; samo prvi ima konkretan plan, ostali su `provisional` (F14.2). */
@Serializable
data class PlannedCycle(
    val ordinal: Int,
    val goal: Goal,
    val templateVersion: String,
    val startDate: LocalDate,
    /** Poslednji dan retesta (deli se sa test nedeljom sledeceg ciklusa). */
    val endDate: LocalDate,
    val developmentWeeks: Int,
    val transitionWeeks: Int,
    val elbowDeloadWeeks: Int,
    val provisional: Boolean,
)

/** Plan ne staje u horizont: predlog manje ciklusa ili produzenja, nikad kraceg oporavka (AT27). */
@Serializable
data class HorizonWarning(
    val requiredWeeks: Int,
    val horizonWeeks: Int,
    /** `macrocycle_fewer_cycles` ili `macrocycle_extend`. */
    val suggestion: ReasonCode,
)

@Serializable
data class MacrocyclePlan(
    val cycles: List<PlannedCycle>,
    val totalWeeks: Int,
    val horizonWarning: HorizonWarning? = null,
    val reasons: List<ReasonCode> = emptyList(),
    val stamp: EngineStamp,
)
