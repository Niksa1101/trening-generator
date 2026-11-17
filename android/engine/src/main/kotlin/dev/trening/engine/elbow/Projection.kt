package dev.trening.engine.elbow

import dev.trening.engine.calendar.addDays
import dev.trening.engine.calendar.diffDays
import dev.trening.engine.calendar.toDayNumber
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.WeekKind
import kotlinx.serialization.Serializable

// Projekcija L/P faza po nedeljama (TECH 4.4, PRD F7.2, F7.10-F7.11; D37-engine). Port `elbow/projection.ts`.
// Iz pocetnih faza i potvrdjene istorije: svaka faza traje PHASE_MIN_WEEKS trening nedelja, pa sledeca (bez skokova).
// Potvrdjena promena je novo sidro od `effectiveFrom`. Broje se samo `trening` nedelje koje pocinju na dan sidra ili
// posle njega (lakat deload, deload i retest zamrzavaju projekciju). Posle L4 / P4 faza ostaje, a broj nedelja u
// fazi raste (L4 plafon do 100%).

/** Nedelja kalendara ciklusa (samo pocetak i vrsta). */
@Serializable
data class ProjectionWeek(
    val weekStart: String,
    val weekKind: WeekKind,
)

@Serializable
data class ProjectionInput(
    val start: ElbowPhases,
    /** Prvi dan prve trening nedelje (sidro pocetnih faza). */
    val trainingStart: String,
    val history: List<PhaseHistoryEntry>,
    /** Nedelje ciklusa; bez kalendara (ili prazan) svaka nedelja od `trainingStart` se broji kao trening. */
    val calendar: List<ProjectionWeek>? = null,
)

/** Projektovana faza jedne vrste. */
@Serializable
data class ProjectedPhase<P : Enum<P>>(
    val phase: P,
    /** Nedelja u fazi (0 = prva). */
    val weekInPhase: Int,
    /** Sidro (pocetak potvrdjene faze). */
    val anchor: String,
    val anchorPhase: P,
)

@Serializable
data class ProjectedPhases(
    val elbow: ProjectedPhase<ElbowPhase>,
    val dips: ProjectedPhase<DipsPhase>,
)

/** Red tabele projekcije po nedeljama kalendara (prikaz F4.3): faze prvog dana nedelje. */
@Serializable
data class ProjectionRow(
    val weekStart: String,
    val weekKind: WeekKind,
    val elbow: ElbowPhase,
    val dips: DipsPhase,
)

private const val DAYS_IN_WEEK = 7

/** Sidro faze; `from` je prazan za pocetno sidro (pre svake potvrdjene promene). */
private data class Anchor<P>(
    val phase: P,
    val from: String,
)

private fun <P> lastAnchor(
    anchors: List<Anchor<P>>,
    date: String,
): Anchor<P> {
    var out: Anchor<P>? = null
    for (a in anchors) {
        // Kod istog datuma vazi kasniji unos (kao `phasesAt`).
        val current = out
        if (a.from <= date && (current == null || a.from >= current.from)) out = a
    }
    return out ?: anchors.first()
}

/** Pocetak nedelje kojoj `date` pripada (po kalendaru ili po 7 dana od `trainingStart`). */
private fun weekStartOf(
    input: ProjectionInput,
    date: String,
): String {
    val calendar = input.calendar
    if (!calendar.isNullOrEmpty()) {
        var ws = calendar.first().weekStart
        for (w in calendar) if (w.weekStart <= date) ws = w.weekStart
        return ws
    }
    val d = diffDays(input.trainingStart, date)
    return addDays(input.trainingStart, Math.floorDiv(d, DAYS_IN_WEEK) * DAYS_IN_WEEK)
}

/** Broj trening nedelja sa pocetkom u [from, before). */
private fun countedWeeks(
    input: ProjectionInput,
    from: String,
    before: String,
): Int {
    val calendar = input.calendar
    if (!calendar.isNullOrEmpty()) {
        return calendar.count { it.weekKind == WeekKind.TRENING && it.weekStart >= from && it.weekStart < before }
    }
    var n = 0
    var ws = input.trainingStart
    while (ws < before) {
        if (ws >= from) n++
        ws = addDays(ws, DAYS_IN_WEEK)
    }
    return n
}

private fun <P : Enum<P>> project(
    order: List<P>,
    anchors: List<Anchor<P>>,
    input: ProjectionInput,
    date: String,
): ProjectedPhase<P> {
    val a = lastAnchor(anchors, date)
    val weeks = countedWeeks(input, a.from, weekStartOf(input, date))
    val start = order.indexOf(a.phase)
    val steps = minOf(order.size - 1 - start, weeks / PHASE_MIN_WEEKS)
    return ProjectedPhase(
        phase = order[start + steps],
        weekInPhase = weeks - steps * PHASE_MIN_WEEKS,
        anchor = a.from.ifEmpty { input.trainingStart },
        anchorPhase = a.phase,
    )
}

/** Projektovane faze na dan [date] (lakat deload `min(L, L1)` primenjuje politika). */
fun projectPhases(
    input: ProjectionInput,
    date: String,
): ProjectedPhases {
    toDayNumber(input.trainingStart)
    // Pocetno sidro je pre svake potvrdjene promene (i one iz test nedelje); nedelje se broje od pocetka.
    val elbowAnchors = mutableListOf(Anchor(input.start.elbow, ""))
    val dipsAnchors = mutableListOf(Anchor(input.start.dips, ""))
    for (h in input.history) {
        when (h) {
            is PhaseHistoryEntry.Elbow -> elbowAnchors += Anchor(h.phase, h.effectiveFrom)
            is PhaseHistoryEntry.Dips -> dipsAnchors += Anchor(h.phase, h.effectiveFrom)
        }
    }
    return ProjectedPhases(
        elbow = project(ElbowPhase.entries, elbowAnchors, input, date),
        dips = project(DipsPhase.entries, dipsAnchors, input, date),
    )
}

/** Projekcija po nedeljama `input.calendar` (za prikaz F4.3): faze prvog dana svake nedelje; lakat deload je najvise L1. */
fun projectionTable(input: ProjectionInput): List<ProjectionRow> =
    input.calendar.orEmpty().map { w ->
        val p = projectPhases(input, w.weekStart)
        val elbow =
            if (w.weekKind == WeekKind.LAKAT_DELOAD && elbowIndex(p.elbow.phase) > elbowIndex(ElbowPhase.L1)) {
                ElbowPhase.L1
            } else {
                p.elbow.phase
            }
        ProjectionRow(w.weekStart, w.weekKind, elbow, p.dips.phase)
    }
