package dev.trening.data.progress

import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.mapper.PlanJson
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.engine.catalog.EXERCISES
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.fromCode
import dev.trening.engine.session.SessionBlock
import dev.trening.engine.session.SessionItem
import dev.trening.engine.session.isOptionalItem
import dev.trening.engine.session.setTarget
import dev.trening.engine.session.statusSetCount
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate

// T066 (PRD F5.4, F16.3, F22): nedeljni volumen i gustina po porodici u tri sloja: baseline, adjusted, actual.
// Serije se broje istim funkcijama kao status dana (`session/SetCount.kt`, D44/D150), pa "urađeno od planiranog"
// nikad ne dobija drugu osnovu od ekrana Trening. Procena (RIR, procenat maxa) ne ulazi u zbir.

/** Najviše nedelja jednog ciklusa na ekranu, od najnovije. */
const val WEEKS_SHOWN = 12

/** Jedna stavka dana sa blokom i redom koji je ulaz u brojanje serija engine-a. */
private class DayItem(
    val entity: PlanItemEntity,
    val block: PlanBlockEntity,
    val sessionBlock: SessionBlock,
    val sessionItem: SessionItem,
    val pattern: Pattern?,
)

private fun PlanDayWithBlocks.dayItems(): List<DayItem> =
    blocks.sortedBy { it.block.position }.flatMap { entry ->
        val rows = entry.items.sortedBy { it.position }
        val sessionItems =
            rows.map {
                SessionItem(
                    it.position,
                    it.reps,
                    it.repsSchemeJson?.let(PlanJson::decodeInts),
                    it.durationSec,
                    it.cancelledFromSet,
                )
            }
        val sessionBlock =
            SessionBlock(
                entry.block.position,
                entry.block.kind,
                entry.block.sets,
                PlanJson.decodeMeta(entry.block.metaJson),
                sessionItems,
            )
        rows.indices.map { i ->
            DayItem(rows[i], entry.block, sessionBlock, sessionItems[i], patternOf(rows[i].exerciseCode))
        }
    }

/** Nepoznat kod vežbe (stariji katalog) ne ruši prikaz: stavka se ne računa ni u jednu porodicu. */
private fun patternOf(code: String): Pattern? = fromCode<ExerciseCode>(code)?.let { EXERCISES[it]?.pattern }

/** Planirana pauza za [sets] serija iste stavke, istim pravilom kao budžet engine-a (EMOM: interval - rad). */
private fun restTotal(
    item: DayItem,
    sets: Int,
): Int {
    if (sets <= 0) return 0
    val block = item.block
    val interval = block.emomIntervalSec
    if (interval != null) {
        val metaWork = PlanJson.decodeMeta(block.metaJson)[MetaKeys.WORK_SEC]?.jsonPrimitive?.intOrNull
        val work = item.entity.durationSec ?: metaWork ?: 0
        return (interval - work).coerceAtLeast(0) * sets
    }
    return (block.restSec ?: 0) * (sets - 1).coerceAtLeast(0)
}

private fun Map<Pattern, FamilyDose>.add(
    pattern: Pattern?,
    dose: FamilyDose,
): Map<Pattern, FamilyDose> {
    if (pattern == null || pattern !in TRACKED_FAMILIES) return this
    return this + (pattern to (getOrDefault(pattern, FamilyDose()) + dose))
}

/** Doza dana po porodici: serije koje ulaze u status dana (bez opcione penalty stavke i prekinutih serija). */
fun plannedDayDose(tree: PlanDayWithBlocks): Map<Pattern, FamilyDose> {
    var result = emptyMap<Pattern, FamilyDose>()
    for (item in tree.dayItems()) {
        val all = statusSetCount(item.sessionBlock, item.sessionItem, item.sessionBlock.items.size)
        val sets = item.sessionItem.cancelledFromSet?.let { minOf(all, it) } ?: all
        if (sets <= 0) continue
        val targets = (0 until sets).map { setTarget(item.sessionItem, it) }
        val dose =
            FamilyDose(
                sets = sets,
                reps = targets.sumOf { it.reps ?: 0 },
                isometricSec = targets.sumOf { it.durationSec ?: 0 },
                restSec = restTotal(item, sets),
            )
        result = result.add(item.pattern, dose)
    }
    return result
}

/** Ostvareno u danu: samo čekirane (`done`) serije snapshot-a; cilj se uzima kad stvarna vrednost nije upisana. */
fun actualDayDose(
    snapshot: PlanDayWithBlocks,
    logs: List<SetLogEntity>,
): Map<Pattern, FamilyDose> {
    val byItem = snapshot.dayItems().associateBy { it.entity.id }
    var result = emptyMap<Pattern, FamilyDose>()
    for ((itemId, rows) in logs.filter { it.done }.groupBy { it.planItemId }) {
        val item = byItem[itemId] ?: continue
        if (isOptionalItem(item.sessionBlock, item.sessionItem)) continue
        val dose =
            FamilyDose(
                sets = rows.size,
                reps = rows.sumOf { it.actualReps ?: it.targetReps ?: 0 },
                isometricSec = rows.sumOf { it.actualDurationSec ?: it.targetDurationSec ?: 0 },
                restSec = restTotal(item, rows.size),
            )
        result = result.add(item.pattern, dose)
    }
    return result
}

private fun List<Map<Pattern, FamilyDose>>.merge(): Map<Pattern, FamilyDose> =
    fold(emptyMap()) { acc, day -> day.entries.fold(acc) { inner, (pattern, dose) -> inner.add(pattern, dose) } }

/** Podaci jednog ciklusa za [buildCycleVolume]; sve je već pročitano iz jedne transakcije. */
class CycleVolumeInput(
    val cycle: CycleEntity,
    /** Važeći redovi nedelja (`PlanDao.currentPlanWeeks`). */
    val weeks: List<PlanWeekEntity>,
    val baselineDays: List<PlanDayWithBlocks>,
    val currentDays: List<PlanDayWithBlocks>,
    val snapshots: List<PlanDayWithBlocks>,
    val sessions: List<SessionEntity>,
    val setLogs: List<SetLogEntity>,
)

/**
 * Nedelje koje su počele do [today], od najnovije. Prilagođeni plan dana je njegov snapshot ako postoji, inače
 * važeći dan plana. Nedelje bez ikakve doze (test, pauza) se izostavljaju.
 */
fun buildCycleVolume(
    input: CycleVolumeInput,
    today: LocalDate,
): CycleVolume {
    val snapshotByDate = input.snapshots.associateBy { it.day.date }
    val logsBySession = input.setLogs.groupBy { it.sessionId }
    val weeks =
        input.weeks
            .filter { it.startDate <= today }
            .map { week ->
                val inWeek = { tree: PlanDayWithBlocks -> tree.day.weekIndex == week.weekIndex }
                val adjustedDays = input.currentDays.filter(inWeek).map { snapshotByDate[it.day.date] ?: it }
                val snapshots = input.snapshots.filter { it.day.date in week.startDate..week.endDate }
                val sessions = input.sessions.filter { it.localDate in week.startDate..week.endDate }
                WeekVolume(
                    cycleId = week.cycleId,
                    weekIndex = week.weekIndex,
                    weekKind = week.weekKind,
                    startDate = week.startDate,
                    endDate = week.endDate,
                    baseline =
                        input.baselineDays
                            .filter(inWeek)
                            .map(::plannedDayDose)
                            .merge(),
                    adjusted = adjustedDays.map(::plannedDayDose).merge(),
                    actual =
                        snapshots
                            .map { actualDayDose(it, logsBySession[it.day.sessionId].orEmpty()) }
                            .merge(),
                    sessions =
                        SessionCounts(
                            completed = sessions.count { it.status == SessionStatus.COMPLETED },
                            partial = sessions.count { it.status == SessionStatus.PARTIAL },
                            skipped = sessions.count { it.status == SessionStatus.SKIPPED },
                        ),
                    inProgress = today <= week.endDate,
                )
            }.filter { it.baselineSets + it.adjustedSets + it.actualSets > 0 }
            .sortedByDescending { it.weekIndex }
            .take(WEEKS_SHOWN)
    return CycleVolume(
        cycleId = input.cycle.id,
        goal = input.cycle.goal,
        templateId = input.cycle.templateId,
        status = input.cycle.status,
        sequenceNo = input.cycle.sequenceNo,
        weeks = weeks,
    )
}
