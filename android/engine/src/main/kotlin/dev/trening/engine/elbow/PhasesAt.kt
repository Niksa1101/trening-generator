package dev.trening.engine.elbow

import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.PhaseHistoryEntry

/**
 * Faze koje vaze na [date]: pocetne + poslednja potvrdjena promena svake vrste (`effectiveFrom <= date`).
 * ISO datumi se porede leksikografski; kod istog datuma vazi kasniji unos (TS `phasesAt`).
 */
fun phasesAt(
    start: ElbowPhases,
    history: List<PhaseHistoryEntry>,
    date: String,
): ElbowPhases {
    var out = start
    var fromElbow = ""
    var fromDips = ""
    for (h in history) {
        if (h.effectiveFrom > date) continue
        when (h) {
            is PhaseHistoryEntry.Elbow -> {
                if (h.effectiveFrom < fromElbow) continue
                fromElbow = h.effectiveFrom
                out = out.copy(elbow = h.phase)
            }
            is PhaseHistoryEntry.Dips -> {
                if (h.effectiveFrom < fromDips) continue
                fromDips = h.effectiveFrom
                out = out.copy(dips = h.phase)
            }
        }
    }
    return out
}
