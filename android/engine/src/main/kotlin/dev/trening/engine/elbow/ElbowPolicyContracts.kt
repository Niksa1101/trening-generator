package dev.trening.engine.elbow

import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.PartialModifiers
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.WeekKind
import kotlinx.serialization.Serializable

// Ulazna tacka lakat rezima za legacy generator (PRD F7, Sistem 13; D32-engine). Port `engine/elbow-policy.ts`.
// Generator ne zna pravila L/P faza: za svaki dan pita politiku za faze, modifikatore bloka (I plafon, V, pauze),
// transformaciju sablonskog dana (zabrane, zamene) i opcije rasporeda. Van lakat rezima politika je identitet
// ([NO_ELBOW_POLICY]); pravu daje [elbowPolicyFactory] (`ElbowPolicy.kt`).

/** Nedelja kalendara ciklusa za koju se pitaju faze. */
@Serializable
data class ElbowWeekContext(
    val template: TemplateId,
    /** 0 = test, 1... kalendarske nedelje posle test nedelje (kao `plan_day.week_index`). */
    val weekIndex: Int,
    val weekKind: WeekKind,
    /** Nedelja sablona (trening i lakat deload), deload 1/2, `null` za test/retest. */
    val templateWeek: Int? = null,
    /** Redni broj trening nedelje sablona (0...), `null` van trening/lakat deload nedelja. */
    val trainingOrdinal: Int? = null,
    /** Prvi dan nedelje (`YYYY-MM-DD`). */
    val weekStart: String,
)

/** Dan unutar nedelje: [ElbowWeekContext] + datum, slot i faze koje je politika dala za taj dan. */
@Serializable
data class ElbowDayContext(
    val template: TemplateId,
    val weekIndex: Int,
    val weekKind: WeekKind,
    val templateWeek: Int? = null,
    val trainingOrdinal: Int? = null,
    val weekStart: String,
    val date: String,
    val weekday: ScheduleDay,
    val role: DayRole,
    /** Upper/noge slot (1...). */
    val slot: Int,
    val templateDay: Int,
    val phases: ElbowPhases,
)

/** Opcije mapiranja nedelje koje daje politika; izostavljeno polje = bez opcije (TS `{}`). */
@Serializable
data class ElbowScheduleOptions(
    /** L0-L2: slot 3 samo EMOM >= 60s (Sistem 13.7). */
    val elbowSlot3EmomOnly: Boolean? = null,
)

/**
 * Prosirenje dana (koraci 5-12) sa modifikatorima po bloku; generator ga daje politici. `modsFor(position, spec)` se
 * spaja sa plafonom slota (`composeModifiers`).
 */
typealias DayExpander = ((position: Int, spec: BlockSpec) -> PartialModifiers) -> List<GeneratedBlock>

interface ElbowPolicy {
    val enabled: Boolean

    /**
     * Faze za dan (L i P); `null` van lakat rezima. Lakat deload nedelja (F7.10) vraca L1 modifikatore kroz faze koje
     * politika ovde odluci (podrazumevano `min(trenutna, L1)`).
     */
    fun phasesFor(
        week: ElbowWeekContext,
        date: String,
    ): ElbowPhases?

    /** Opcije mapiranja nedelje (poziva se jednom po nedelji, sa fazama prvog dana nedelje). */
    fun scheduleOptions(
        week: ElbowWeekContext,
        phases: ElbowPhases?,
    ): ElbowScheduleOptions

    /** Zabrane i strukturne izmene sablonskog dana pre prosirenja (AZ/MAX/top/myo, EMOM < 60s...). */
    fun transformDay(
        day: TemplateDay,
        ctx: ElbowDayContext,
    ): TemplateDay

    /** Modifikatori bloka (koraci 6, 7, 9, 10). Spajaju se sa plafonom slota (`composeModifiers`). */
    fun modifiers(ctx: ElbowDayContext): PartialModifiers

    /** Najmanji EMOM interval (s) posle faktora pauze; `null` = bez ogranicenja (L0-L1: 60). */
    fun minEmomIntervalSec(ctx: ElbowDayContext): Int?

    /**
     * Opciono: prosirenje dana pod kontrolom politike (tolerisano ukupno, rast <= 15%/ned.); `null` = politika ga ne
     * radi, pa generator radi `expand { _, _ -> modifiers(ctx) }`. Poziva se hronoloski.
     */
    fun expandDay(
        ctx: ElbowDayContext,
        specs: List<BlockSpec>,
        expand: DayExpander,
    ): List<GeneratedBlock>? = null
}

/** Ulaz koji fabrika dobija (podskup `CycleInput`, bez zavisnosti od generatora). */
@Serializable
data class ElbowPolicyInput(
    val elbowMode: Boolean,
    val startPhases: ElbowPhases? = null,
    val tolerated: List<ToleratedVolume>? = null,
    /** Efektivni maxevi ciklusa (zamene od S kad nema P, tolerisano po seriji, zgib < 8). */
    val maxes: MaxTable? = null,
    /** Prvi dan prve trening nedelje (sidro pocetnih faza za projekciju). */
    val trainingStart: String? = null,
    /** Nedelje kalendara (projekcija broji samo `trening` nedelje). */
    val calendar: List<ProjectionWeek>? = null,
)

typealias ElbowPolicyFactory = (ElbowPolicyInput, List<PhaseHistoryEntry>) -> ElbowPolicy

/** Van lakat rezima: identitet (TS `NO_ELBOW_POLICY`). */
val NO_ELBOW_POLICY: ElbowPolicy = NoElbowPolicy

private object NoElbowPolicy : ElbowPolicy {
    override val enabled: Boolean = false

    override fun phasesFor(
        week: ElbowWeekContext,
        date: String,
    ): ElbowPhases? = null

    override fun scheduleOptions(
        week: ElbowWeekContext,
        phases: ElbowPhases?,
    ): ElbowScheduleOptions = ElbowScheduleOptions()

    override fun transformDay(
        day: TemplateDay,
        ctx: ElbowDayContext,
    ): TemplateDay = day

    override fun modifiers(ctx: ElbowDayContext): PartialModifiers = PartialModifiers.NONE

    override fun minEmomIntervalSec(ctx: ElbowDayContext): Int? = null
}
