package dev.trening.data.repo

import android.database.sqlite.SQLiteConstraintException
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.mapper.PlanJson
import dev.trening.data.db.relation.PlanBlockWithItems
import dev.trening.data.tx.TransitionCommand
import dev.trening.data.tx.TransitionRunner
import dev.trening.data.tx.VersionedState
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.injury.relativeToStoredPhases
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.Dose
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SessionEndReason
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.fromCode
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.safety.StopItem
import dev.trening.engine.safety.StopMark
import dev.trening.engine.safety.forStoredPhases
import dev.trening.engine.safety.stopMarks
import dev.trening.engine.safety.stopsSession
import dev.trening.engine.session.DayStatusResult
import dev.trening.engine.session.SetMark
import dev.trening.engine.session.itemSetCount
import dev.trening.engine.session.resolveDayStatus
import dev.trening.engine.state.Event
import dev.trening.engine.state.Events
import dev.trening.engine.state.GuardContext
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import dev.trening.engine.validation.validatePlan
import java.time.Instant
import java.time.LocalDate

/** Primena bezbednosnih ograničenja na današnji snapshot u transakciji pozivaoca. */
internal class SessionSafety(
    db: TreningDatabase,
) {
    private val sessions = db.sessionDao()
    private val plans = db.planDao()
    private val runner = TransitionRunner(db)

    class StopContext(
        val reason: ReasonCode,
        val hardStop: Boolean,
        val key: String,
        val now: Instant,
        val today: LocalDate,
        val phaseHistory: List<PhaseHistoryEntry> = emptyList(),
    )

    class StopResult(
        val stoppedItems: Int = 0,
        val sessionClosed: Boolean = false,
        val todaySkipped: Boolean = false,
    )

    suspend fun stopToday(
        session: SessionEntity?,
        constraints: List<SafetyConstraints>,
        context: StopContext,
        config: RuleConfig,
        doseConstraints: SafetyConstraints? = null,
    ): StopResult =
        when {
            session?.status == SessionStatus.IN_PROGRESS ->
                stopInProgress(
                    session,
                    constraints,
                    context,
                    config,
                    doseConstraints,
                )
            context.hardStop && (session == null || session.status in OPEN) -> skipNotStarted(session, context)
            else -> StopResult()
        }

    /** DB 5.5 korak 2: pogođene stavke dobijaju `cancelled_from_set` = prva nečekirana serija; čekirane ostaju. */
    private suspend fun stopInProgress(
        session: SessionEntity,
        constraints: List<SafetyConstraints>,
        context: StopContext,
        config: RuleConfig,
        doseConstraints: SafetyConstraints?,
    ): StopResult {
        val tree = sessions.snapshotOfSession(session.id) ?: return StopResult()
        val logs = sessions.setLogsOfSession(session.id)
        val done = logs.filter { it.done }.groupBy({ it.planItemId }, { it.setIndex })
        val itemIds = mutableMapOf<Pair<Int, Int>, Long>()
        val sessionDay = tree.toSessionDay().first
        val items =
            tree.blocks.flatMap { entry ->
                val rows = entry.items.sortedBy { it.position }
                val sessionBlock = sessionDay.blocks.first { it.position == entry.block.position }
                rows.mapNotNull { row ->
                    val exercise = fromCode<ExerciseCode>(row.exerciseCode) ?: return@mapNotNull null
                    val sessionItem = sessionBlock.items.first { it.position == row.position }
                    itemIds[entry.block.position to row.position] = row.id
                    StopItem(
                        blockPosition = entry.block.position,
                        itemPosition = row.position,
                        blockKind = entry.block.kind,
                        exercise = exercise,
                        setCount = itemSetCount(sessionBlock, sessionItem, sessionBlock.items.size),
                        done = done[row.id].orEmpty().toSet(),
                        cancelledFromSet = row.cancelledFromSet,
                    )
                }
            }
        val stopAll = constraints.any { it.stopsSession() }
        val blocked = constraints.flatMap { stopMarks(items, it) }
        val adjustments = mutableListOf<PlanAdjustmentEntity>()
        val doseMarks = mutableListOf<StopMark>()
        if (!stopAll && doseConstraints != null) {
            val current = tree.toDraftDay(WeekKind.TRENING)
            val limits =
                doseConstraints
                    .forStoredPhases(current.elbowPhase, current.dipsPhase, context.phaseHistory, context.today)
                    .relativeToStoredPhases(current.elbowPhase, current.dipsPhase)
            val allowed = validatePlan(PlanDraft(listOf(current)), limits, config).draft.days.single()
            val allowedBlocks = allowed.blocks.associateBy { it.position }
            val rows = tree.blocks.associateBy { it.block.position }
            val blockedItems = blocked.map { it.blockPosition to it.itemPosition }.toSet()
            for (item in items) {
                val key = item.blockPosition to item.itemPosition
                if (key in blockedItems) continue
                val end = minOf(item.setCount, item.cancelledFromSet ?: item.setCount)
                val pending = (0 until end).filter { it !in item.done }
                if (pending.isEmpty()) continue
                val before = current.blocks.first { it.position == item.blockPosition }
                val after = allowedBlocks[item.blockPosition]
                val beforeItem = before.items.first { it.position == item.itemPosition }
                val afterItem = after?.items?.firstOrNull { it.position == item.itemPosition }
                val sameLayout = after != null && before.copy(items = emptyList()) == after.copy(items = emptyList())
                if (sameLayout && beforeItem == afterItem) continue
                val canReduceItem =
                    sameLayout && before.kind != BlockKind.EMOM &&
                        afterItem != null && canReduceItemDose(beforeItem, afterItem)
                val straight = after != null && canReduceStraightDose(before, after)
                if (after == null || afterItem == null || (!straight && !canReduceItem)) {
                    doseMarks += StopMark(item.blockPosition, item.itemPosition, pending.first())
                    continue
                }
                val allowedSets = if (straight) checkNotNull(after.sets) else item.setCount
                val remaining = (allowedSets - item.done.size).coerceAtLeast(0)
                pending.getOrNull(remaining)?.let { doseMarks += StopMark(item.blockPosition, item.itemPosition, it) }
                if (remaining > 0) {
                    val row = rows.getValue(item.blockPosition)
                    adjustments += doseChanges(row, session.id, before, after, beforeItem, afterItem, context)
                }
            }
        }
        val marks =
            (blocked + doseMarks)
                .groupBy { it.blockPosition to it.itemPosition }
                .map { (_, list) -> list.minBy(StopMark::cancelFrom) }
        var stopped = 0
        for (mark in marks) {
            val itemId = checkNotNull(itemIds[mark.blockPosition to mark.itemPosition])
            if (sessions.cancelSnapshotItemFrom(itemId, mark.cancelFrom, context.reason) == 1) {
                stopped++
                adjustments +=
                    PlanAdjustmentEntity(
                        sessionId = session.id,
                        scope = AdjustmentScope.ITEM,
                        action = AdjustmentAction.STOP_REMAINING,
                        planDayId = tree.day.id,
                        planItemId = itemId,
                        setIndex = mark.cancelFrom,
                        reasonCode = context.reason,
                        source = ChangeSource.SAFETY,
                        createdAt = context.now,
                    )
            }
        }
        if (adjustments.isNotEmpty()) sessions.insertPlanAdjustments(adjustments)

        // Posle prekida: cela sesija staje (hitni simptomi), ili se zatvara kad ništa obavezno nije ostalo.
        val updated = checkNotNull(sessions.snapshotOfSession(session.id))
        val (day, positions) = updated.toSessionDay()
        val setMarks =
            logs.mapNotNull { log ->
                positions[log.planItemId]?.let { (block, item) -> SetMark(block, item, log.setIndex, log.done) }
            }
        val status = (resolveDayStatus(day, setMarks) as? DayStatusResult.Resolved)?.status
        val event =
            when {
                status == SessionStatus.COMPLETED -> Events.Session.COMPLETE
                stopAll && status == SessionStatus.PARTIAL -> Events.Session.FINISH_PARTIAL
                else -> null
            }
        val closed =
            event != null &&
                transitionSession(session, event, null, context, SessionEndReason.SAFETY_STOP)
        return StopResult(stoppedItems = stopped, sessionClosed = closed)
    }

    private fun canReduceStraightDose(
        before: GeneratedBlock,
        after: GeneratedBlock,
    ): Boolean {
        if (before.kind != BlockKind.RAVNE || before.sets == null || after.sets == null) return false
        val old = before.items.singleOrNull() ?: return false
        val new = after.items.singleOrNull() ?: return false
        if (!canReduceItemDose(old, new)) return false
        val rest =
            if (before.restKind == RestKind.PO_PONAVLJANJU) {
                before.copy(restPerRepSec = after.restPerRepSec)
            } else {
                before.copy(restSec = after.restSec)
            }
        return rest.copy(sets = after.sets, items = after.items) == after
    }

    private fun canReduceItemDose(
        before: GeneratedItem,
        after: GeneratedItem,
    ): Boolean = before.repsScheme == null && before.copy(reps = after.reps, pct = after.pct) == after

    /** Čekirani ciljevi ostaju u set_log. Broj kvadrata ostaje isti, a višak se prekida. */
    @Suppress("LongParameterList")
    private fun doseChanges(
        entry: PlanBlockWithItems,
        sessionId: Long,
        before: GeneratedBlock,
        after: GeneratedBlock,
        old: GeneratedItem,
        new: GeneratedItem,
        context: StopContext,
    ): List<PlanAdjustmentEntity> {
        val row = entry.items.first { it.position == old.position }
        val changes = mutableListOf<PlanAdjustmentEntity>()

        fun adjustment(
            action: AdjustmentAction,
            old: Dose,
            new: Dose,
            item: Boolean,
        ) = PlanAdjustmentEntity(
            sessionId = sessionId,
            scope = if (item) AdjustmentScope.ITEM else AdjustmentScope.BLOCK,
            action = action,
            planDayId = entry.block.planDayId,
            planBlockId = entry.block.id,
            planItemId = row.id.takeIf { item },
            reasonCode = context.reason,
            source = ChangeSource.SAFETY,
            beforeJson = PlanJson.encodeDose(old),
            afterJson = PlanJson.encodeDose(new),
            createdAt = context.now,
        )
        if (old.pct !=
            new.pct
        ) {
            changes += adjustment(AdjustmentAction.REDUCE_PCT, Dose(pct = old.pct), Dose(pct = new.pct), true)
        }
        if (old.reps !=
            new.reps
        ) {
            changes +=
                adjustment(AdjustmentAction.REDUCE_REPS, Dose(reps = old.reps), Dose(reps = new.reps), true)
        }
        val perRep = before.restKind == RestKind.PO_PONAVLJANJU
        val oldRest = if (perRep) before.restPerRepSec else before.restSec
        val newRest = if (perRep) after.restPerRepSec else after.restSec
        if (oldRest !=
            newRest
        ) {
            changes +=
                adjustment(AdjustmentAction.EXTEND_REST, Dose(restSec = oldRest), Dose(restSec = newRest), false)
        }
        return changes
    }

    /** Hard stop pre početka: današnji trening se preskače (razlog `safety`); dan bez plana treninga se ne dira. */
    private suspend fun skipNotStarted(
        session: SessionEntity?,
        context: StopContext,
    ): StopResult {
        val planDay = plans.currentPlanDayOn(context.today) ?: return StopResult()
        if (planDay.dayType == DayType.ODMOR) return StopResult()
        val existing = session ?: createSession(planDay, context)
        val skipped = transitionSession(existing, Events.Session.SKIP, SkipReason.SAFETY, context, null)
        return StopResult(todaySkipped = skipped)
    }

    private suspend fun createSession(
        planDay: dev.trening.data.db.entity.PlanDayEntity,
        context: StopContext,
    ): SessionEntity {
        val version = plans.planVersion(planDay.planVersionId)
        val entity =
            SessionEntity(
                cycleId = planDay.cycleId,
                localDate = context.today,
                planDayId = planDay.id,
                readinessStatus = ReadinessStatus.MISSING,
                engineVersion = version?.engineVersion,
                ruleConfigId = version?.ruleConfigId,
                createdAt = context.now,
                updatedAt = context.now,
            )
        val id =
            try {
                sessions.insertSession(entity)
            } catch (duplicate: SQLiteConstraintException) {
                sessions.sessionOn(context.today)?.id ?: throw duplicate
            }
        return checkNotNull(sessions.session(id))
    }

    private suspend fun transitionSession(
        session: SessionEntity,
        event: Event,
        skipReason: SkipReason?,
        context: StopContext,
        endReason: SessionEndReason?,
    ): Boolean {
        val stored =
            runner.run(
                command =
                    TransitionCommand(
                        idempotencyKey = "${context.key}:session:${event.code}",
                        name = "Session.${event.code}",
                        machine = Machine.SESSION,
                        entityId = session.id,
                        expectedVersion = session.version,
                        event = event,
                        source = ChangeSource.SAFETY,
                        occurredAt = context.now,
                        localDate = context.today,
                    ),
                load = { sessions.session(session.id)?.let { VersionedState(State(it.status.code), it.version) } },
                update = { to, expected ->
                    val status = checkNotNull(fromCode<SessionStatus>(to.code))
                    val closing = status == SessionStatus.COMPLETED || status == SessionStatus.PARTIAL
                    sessions.transitionSession(
                        id = session.id,
                        expectedVersion = expected,
                        status = status,
                        endedAt = if (closing) context.now else null,
                        endReason = if (closing) endReason else null,
                        skipReason = skipReason,
                        now = context.now,
                    )
                },
                guards = { GuardContext(skipReason = skipReason) },
            )
        return stored.status == CommandStatus.APPLIED
    }

    private companion object {
        val OPEN = setOf(SessionStatus.PLANNED, SessionStatus.READY, SessionStatus.ADJUSTED)
    }
}
