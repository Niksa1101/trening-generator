@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.periodization

import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.Goal
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.WeekKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Ugovor `buildMacrocycle` (PRD F13.2-F14.2, D151-engine).

/** Ulaz Macrocycle Builder-a (wizard korak `proposal`). */
@Serializable
data class MacrocycleInput(
    /** Prvi dan prve test nedelje (podrazumevano sledeci ponedeljak, bira app: `Priorities.defaultStartDate`). */
    val startDate: LocalDate,
    /** Horizont u nedeljama: 12, 26 ili 52 (PRD F13.3); svaka vrednost >= 1 je dozvoljena (produzenje). */
    val horizonWeeks: Int,
    /** Prioriteti ciljeva u procentima (zbir 100, `Priorities.fromAnswers` / `Priorities.validate`). */
    val priorities: Map<Goal, Int>,
    /** Cilj koji je korisnik oznacio kao najvazniji (tie-break pri jednakim prioritetima). */
    val mostImportant: Goal? = null,
    val elbowMode: Boolean,
    val schedule: Schedule,
    /** Prelazne nedelje po ciklusu (1-2); `null` = `config.deload.transitionWeeksDefault` (PRD 3.1). */
    val transitionWeeks: Int? = null,
    /** Opcioni ciljni datum (PRD F13.2): zadnji dan do kog plan treba da stane, uz horizont (AT27). */
    val targetDate: LocalDate? = null,
    val firstGoal: Goal? = null,
)

/** Jedan planirani ciklus; samo prvi ima konkretan plan, ostali su `provisional` (F14.2). */
@Serializable
data class PlannedCycle(
    val ordinal: Int,
    val goal: Goal,
    val templateVersion: String,
    /** Prvi dan test nedelje ciklusa (kod `ordinal > 1` to je retest nedelja prethodnog ciklusa). */
    val startDate: LocalDate,
    /** Poslednji dan retesta (deli se sa test nedeljom sledeceg ciklusa). */
    val endDate: LocalDate,
    val developmentWeeks: Int,
    val transitionWeeks: Int,
    val elbowDeloadWeeks: Int,
    val provisional: Boolean,
)

/** Jedna nedelja vremenske linije makrociklusa (osnova za prikaz Plana; detalj nedelje gradi `buildWeek`). */
@Serializable
data class PlannedWeek(
    /** Redni broj nedelje od 1. */
    val index: Int,
    val startDate: LocalDate,
    val kind: WeekKind,
    /** Ciklus kome nedelja pripada; retest nedelja pripada ciklusu koji zavrsava, a test nedelja sledeceg je ista nedelja. */
    val cycleOrdinal: Int,
)

/** Plan ne staje u horizont: predlog manje ciklusa ili produzenja, nikad kraceg oporavka (AT27). */
@Serializable
data class HorizonWarning(
    /** Nedelje potrebne da svaki cilj sa prioritetom > 0 dobije bar jedan ciklus (uz test i retest nedelje). */
    val requiredWeeks: Int,
    /** Raspolozive nedelje: horizont, ili krace ako ciljni datum pada ranije. */
    val horizonWeeks: Int,
    /** `macrocycle_fewer_cycles` (plan je skracen na cikluse koji staju) ili `macrocycle_extend` (ni prvi ne staje). */
    val suggestion: ReasonCode,
    /** Za koliko nedelja treba produziti horizont da plan stane ceo. */
    val extensionWeeks: Int = 0,
    /** Broj ciklusa u predlozenom (skracenom) planu. */
    val fittingCycles: Int = 0,
    /** Ciljni datum je stroziji od horizonta. */
    val limitedByTargetDate: Boolean = false,
)

/**
 * Orijentacioni makrociklus. `cycles.first()` je predlog prvog challenga (jedini sa konkretnim planom);
 * nigde nema buducih maxeva.
 */
@Serializable
data class MacrocyclePlan(
    val cycles: List<PlannedCycle>,
    /** Ukupno nedelja: test + svi ciklusi (retest je deljen sa narednim testom). */
    val totalWeeks: Int,
    val horizonWarning: HorizonWarning? = null,
    val reasons: List<ReasonCode> = emptyList(),
    val stamp: EngineStamp,
    /** Potvrdjeni prioriteti (zbir 100), svi ciljevi u redosledu `Goal`. */
    val priorities: Map<Goal, Int> = emptyMap(),
    val weeks: List<PlannedWeek> = emptyList(),
)
