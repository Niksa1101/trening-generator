package dev.trening.data.repo

import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.mapper.PlanJson
import dev.trening.data.db.relation.PlanBlockWithItems
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.SkipReason
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.fromCode
import dev.trening.engine.readiness.MovementConditions
import dev.trening.engine.readiness.PainKey
import dev.trening.engine.readiness.PostWorkoutFacts
import dev.trening.engine.readiness.SessionComparisonKey
import dev.trening.engine.readiness.SessionTolerance
import dev.trening.engine.readiness.largestPainRise
import dev.trening.engine.session.SessionBlock
import dev.trening.engine.session.SessionItem
import dev.trening.engine.session.isOptionalItem
import dev.trening.engine.session.itemSetCount
import dev.trening.engine.session.setTarget

// Tolerancija završenih sesija iz sačuvanih podataka (T076, PRD F16.1, F16.3). Isti čitalac koristi trend
// reaktivnog deloada (`ReactiveDeloadRepository`) i trend training maxa (T083: `SessionEvidence.toTolerance()`).

/** Sve što se zna o jednoj završenoj sesiji za procenu tolerancije. */
internal class SessionEvidence(
    val session: SessionEntity,
    val weekKind: WeekKind?,
    val facts: PostWorkoutFacts,
    /** Sesija je namerno smanjena (dnevna korekcija ili ručno smanjenje) pa se ne računa kao neuspeh (F16.3 PK). */
    val modified: Boolean,
    /** Ostvareno / planirano po snapshot-u sesije (1.0 = plan), `null` kad se ne može izračunati. */
    val performanceRatio: Double?,
    val comparison: SessionComparisonKey?,
) {
    fun toTolerance(): SessionTolerance =
        SessionTolerance(
            date = session.localDate,
            toleratedWell = facts.toleratedWell,
            sessionRpe = session.sessionRpe,
            performanceRatio = performanceRatio,
            intentionallyModified = modified,
            comparison = comparison,
            worseRir = facts.worseRir,
        )
}

internal class SessionTolerances(
    private val db: TreningDatabase,
) {
    private val sessions get() = db.sessionDao()
    private val plans get() = db.planDao()
    private val weekKinds = mutableMapOf<Long, Map<Long, WeekKind>>()

    suspend fun evidence(session: SessionEntity): SessionEvidence {
        val tree = sessions.snapshotOfSession(session.id)
        val logs = sessions.setLogsOfSession(session.id)
        val after = sessions.postTrainingPainOn(session.localDate)
        val before = sessions.preTrainingPainBetween(session.localDate, session.localDate)
        val items =
            tree
                ?.blocks
                .orEmpty()
                .flatMap { it.items }
                .associateBy { it.id }
        val deficits =
            logs
                .filter { it.isRirReference && it.rir != null }
                .mapNotNull { log ->
                    items[log.planItemId]?.targetRir?.let { target -> target - checkNotNull(log.rir) }
                }
        val facts =
            PostWorkoutFacts(
                sessionRpe = session.sessionRpe,
                painAfter = after.maxOfOrNull { it.score },
                painRise = largestPainRise(before.maxByPainKey(), after.maxByPainKey()),
                techniqueLost = logs.any { it.techniqueOk == false },
                rirDeficit = deficits.maxOrNull()?.coerceAtLeast(0),
                skippedForBody = logs.any { !it.done && it.skipReason in BODY_REASONS },
            )
        return SessionEvidence(
            session = session,
            weekKind = weekKindOf(session),
            facts = facts,
            modified = sessions.adjustmentsOfSession(session.id).isNotEmpty(),
            performanceRatio = tree?.let { ratio(it, logs) },
            comparison = tree?.let { comparisonKey(session, it, logs) },
        )
    }

    private suspend fun weekKindOf(session: SessionEntity): WeekKind? {
        val day = plans.planDay(session.planDayId) ?: return null
        val byWeek =
            weekKinds.getOrPut(day.planVersionId) {
                plans.planWeeks(day.planVersionId).associate { it.id to it.weekKind }
            }
        return byWeek[day.planWeekId]
    }

    private suspend fun comparisonKey(
        session: SessionEntity,
        tree: PlanDayWithBlocks,
        logs: List<SetLogEntity>,
    ): SessionComparisonKey? {
        val version = plans.planDay(session.planDayId)?.let { plans.planVersion(it.planVersionId) }
        val templateDay = tree.day.templateDay
        if (version == null || version.templateVersion.isBlank() || templateDay == null || templateDay <= 0) return null
        val lastDone = logs.filter { it.done }.associateBy({ it.planItemId }, { it }).toMap()
        val movements =
            tree.blocks.sortedBy { it.block.position }.flatMap { block ->
                block.items.sortedBy { it.position }.mapNotNull { item -> movement(item, lastDone[item.id]) }
            }
        if (movements.isEmpty()) return null
        return SessionComparisonKey(version.templateVersion, templateDay, movements)
    }

    /** Stvarni uslovi poslednje urađene serije imaju prednost nad planiranim (guma, visina, opterećenje). */
    private fun movement(
        item: PlanItemEntity,
        log: SetLogEntity?,
    ): MovementConditions? {
        val code = fromCode<ExerciseCode>(item.exerciseCode) ?: return null
        return MovementConditions(
            exercise = code,
            band = log?.bandLabel ?: item.bandLabel,
            supportHeightCm = log?.supportHeightCm ?: item.supportHeightCm,
            tempo = item.tempo,
            variantCode = item.variantCode,
            loadG = log?.loadG ?: item.loadG,
        )
    }

    private fun ratio(
        tree: PlanDayWithBlocks,
        logs: List<SetLogEntity>,
    ): Double? {
        val byKey = logs.associateBy { it.planItemId to it.setIndex }
        var planned = 0
        var actual = 0
        for (block in tree.blocks) {
            for (item in block.items) {
                for (index in setIndexes(block, item)) {
                    val target = setTarget(item.toSessionItem(), index)
                    val log = byKey[item.id to index]?.takeIf { it.done }
                    val plannedDose =
                        log?.targetReps ?: log?.targetDurationSec ?: target.reps ?: target.durationSec ?: 0
                    planned += plannedDose
                    actual +=
                        log?.let { it.actualReps ?: it.actualDurationSec ?: plannedDose } ?: 0
                }
            }
        }
        return if (planned > 0) actual.toDouble() / planned else null
    }

    /** Indeksi serija stavke koje ulaze u plan (bez opcione penalty serije i serija posle bezbednosnog prekida). */
    fun setIndexes(
        block: PlanBlockWithItems,
        item: PlanItemEntity,
    ): IntRange {
        val sessionBlock = block.toSessionBlock()
        val sessionItem = item.toSessionItem()
        if (isOptionalItem(sessionBlock, sessionItem)) return IntRange.EMPTY
        val count = itemSetCount(sessionBlock, sessionItem, block.items.size)
        return 0 until minOf(count, item.cancelledFromSet ?: Int.MAX_VALUE)
    }

    companion object {
        val BODY_REASONS = setOf(SkipReason.FATIGUE, SkipReason.PAIN)

        /** Blokovi čija se radna serija pita za RIR (glavni rad, ne ABS/HIIT/test). */
        val RIR_KINDS =
            setOf(
                BlockKind.RAVNE,
                BlockKind.TOP_BACKOFF,
                BlockKind.SUPERSET,
                BlockKind.SILAZNE,
                BlockKind.TEMPO,
                BlockKind.TALAS,
                BlockKind.KOMPLEKS,
            )

        fun isMain(item: PlanItemEntity): Boolean = item.role == ItemRole.MAIN
    }
}

private fun List<PainLogEntity>.maxByPainKey(): Map<PainKey, Int> =
    groupingBy { PainKey(it.region, it.location) }.fold(0) { worst, pain -> maxOf(worst, pain.score) }

internal fun PlanBlockWithItems.toSessionBlock(): SessionBlock =
    SessionBlock(block.position, block.kind, block.sets, PlanJson.decodeMeta(block.metaJson))

internal fun PlanItemEntity.toSessionItem(): SessionItem =
    SessionItem(position, reps, repsSchemeJson?.let(PlanJson::decodeInts), durationSec, cancelledFromSet)
