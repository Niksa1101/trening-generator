package dev.trening.data.progress

import dev.trening.data.db.dao.AccessorySetRow

// T066: kg / ponavljanja / RIR pomoćnih vežbi (PRD F20.4, F22). Niz je uporediv samo pod istim uslovima
// (vežba, varijanta, guma, visina oslonca); promena težine ili uslova je nov niz, ne napredak ni nazadovanje.

private const val STAGNATION_POINTS = 3

private data class AccessoryKey(
    val exerciseCode: String,
    val variantCode: String,
    val bandLabel: String?,
    val supportHeightCm: Int?,
)

fun buildAccessorySeries(rows: List<AccessorySetRow>): List<AccessorySeries> =
    rows
        .groupBy { AccessoryKey(it.exerciseCode, it.variantCode, it.bandLabel, it.supportHeightCm) }
        .map { (key, members) ->
            val points =
                members.groupBy { it.date }.toSortedMap().map { (date, sets) ->
                    val reps = sets.mapNotNull { it.reps }
                    val rirs = sets.mapNotNull { it.rir }
                    AccessoryPoint(
                        date = date,
                        sets = sets.size,
                        loadG = sets.mapNotNull { it.loadG }.maxOrNull(),
                        totalReps = reps.sum(),
                        avgRepsPerSet = reps.takeIf { it.isNotEmpty() }?.average(),
                        totalDurationSec = sets.sumOf { it.durationSec ?: 0 },
                        avgRir = rirs.takeIf { it.isNotEmpty() }?.average(),
                    )
                }
            AccessorySeries(
                exerciseCode = key.exerciseCode,
                variantCode = key.variantCode,
                bandLabel = key.bandLabel,
                supportHeightCm = key.supportHeightCm,
                points = points,
                change = if (points.size >= 2) accessoryChange(points[points.size - 2], points.last()) else null,
                stagnant = points.size >= STAGNATION_POINTS && points.takeLast(STAGNATION_POINTS).sameWork(),
            )
        }.sortedWith(compareBy({ it.exerciseCode }, { it.variantCode }, { it.bandLabel ?: "" }))

private fun accessoryChange(
    before: AccessoryPoint,
    after: AccessoryPoint,
): AccessoryChange {
    val loadBefore = before.loadG
    val loadAfter = after.loadG
    if (loadBefore != null && loadAfter != null && loadBefore != loadAfter) {
        return AccessoryChange(AccessoryChangeKind.LOAD, if (loadAfter > loadBefore) Trend.UP else Trend.DOWN)
    }
    val repsBefore = before.avgRepsPerSet
    val repsAfter = after.avgRepsPerSet
    if (repsBefore != null && repsAfter != null && repsBefore != repsAfter) {
        return AccessoryChange(AccessoryChangeKind.REPS, if (repsAfter > repsBefore) Trend.UP else Trend.DOWN)
    }
    return AccessoryChange(AccessoryChangeKind.NONE, Trend.SAME)
}

private fun List<AccessoryPoint>.sameWork(): Boolean =
    all {
        it.loadG == first().loadG &&
            it.avgRepsPerSet == first().avgRepsPerSet
    }
