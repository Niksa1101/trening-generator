package dev.trening.app.feature.napredak

import dev.trening.data.progress.ProgressSnapshot

/** Statistika na vrhu Napretka (D238), izvedena iz nedelja volumena svih ciklusa. */
internal data class TrainingStats(
    val completed: Int,
    val partial: Int,
    val skipped: Int,
    /** Urađene od prilagođenih serija u završenim nedeljama; `null` dok takve nedelje nema. */
    val planPct: Int?,
)

private const val PERCENT = 100

internal fun trainingStats(snapshot: ProgressSnapshot): TrainingStats {
    val weeks = snapshot.volume.flatMap { it.weeks }
    // Iste nedelje za koje i red nedelje ima procenat: nisu u toku i imaju plan.
    val finished = weeks.filter { it.actualOfAdjustedPct != null }
    val planned = finished.sumOf { it.adjustedSets }
    return TrainingStats(
        completed = weeks.sumOf { it.sessions.completed },
        partial = weeks.sumOf { it.sessions.partial },
        skipped = weeks.sumOf { it.sessions.skipped },
        planPct = if (planned == 0) null else finished.sumOf { it.actualSets } * PERCENT / planned,
    )
}
