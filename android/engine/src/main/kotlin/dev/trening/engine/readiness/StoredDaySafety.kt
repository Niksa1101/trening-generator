package dev.trening.engine.readiness

import dev.trening.engine.elbow.ProjectionInput
import dev.trening.engine.elbow.projectPhases
import dev.trening.engine.injury.InjuryInput
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.injury.injuryConstraints
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases

/**
 * Ograničenja faza sačuvanog dana: zabrane, procentualni plafoni nedelje u fazi, dani vuče i EMOM interval. Faktore
 * volumena i pauze dan već sadrži, pa validator dobija `relativeToStoredPhases` (D232).
 */
internal fun storedDaySafety(
    day: DraftDay?,
    timeline: PhaseTimeline,
): SafetyConstraints {
    if (day == null || (day.elbowPhase == null && day.dipsPhase == null)) return SafetyConstraints()
    val date = day.date.toString()
    val trainingStart =
        timeline.calendar.firstOrNull()?.weekStart ?: timeline.history.minOfOrNull { it.effectiveFrom } ?: date
    val projected =
        projectPhases(
            ProjectionInput(
                start = ElbowPhases(ElbowPhase.L0, DipsPhase.P0),
                trainingStart = trainingStart,
                history = timeline.history,
                calendar = timeline.calendar.ifEmpty { null },
            ),
            date,
        )
    // Kao u generatoru: nedelja u fazi vazi samo kada se faza dana slaze sa projekcijom.
    return injuryConstraints(
        InjuryInput(BodyRegion.ELBOW),
        day.elbowPhase,
        day.dipsPhase,
        emptyList(),
        day.date,
        elbowWeek = if (projected.elbow.phase == day.elbowPhase) projected.elbow.weekInPhase else 0,
        dipsWeek = if (projected.dips.phase == day.dipsPhase) projected.dips.weekInPhase else 0,
    )
}
