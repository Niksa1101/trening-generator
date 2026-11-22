package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.mapper.AuditDetails
import dev.trening.data.db.mapper.decodePlannedCycles
import dev.trening.data.db.mapper.toPlannedCyclesJson
import dev.trening.data.tx.AuditedChange
import dev.trening.data.tx.StaleStateException
import dev.trening.data.tx.TransitionCommand
import dev.trening.data.tx.TransitionKeys
import dev.trening.data.tx.TransitionRunner
import dev.trening.data.tx.VersionedState
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.SessionEndReason
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.fromCode
import dev.trening.engine.periodization.PlannedCycle
import dev.trening.engine.state.Events
import dev.trening.engine.state.GuardContext
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import dev.trening.engine.state.TransitionResult
import dev.trening.engine.state.transition
import kotlinx.serialization.SerializationException
import java.time.Instant
import java.time.LocalDate

/** Ishod komande nad ciklusom (T067); ekran ga pretvara u poruku, a nikad ne vidi izuzetak guard-a. */
sealed interface CycleActionResult {
    /** Primenjeno, ili sačuvan rezultat iste komande (dupli tap). */
    data class Applied(
        val closedPlanDayIds: List<Long> = emptyList(),
    ) : CycleActionResult

    /** Ciklus ili makrociklus se promenio posle prikaza; pregled se osvežava. */
    data object Stale : CycleActionResult

    data object Missing : CycleActionResult

    /** Mašina stanja ili pravilo odbija komandu (npr. ciklus je već završen). */
    data class NotAllowed(
        val reason: ReasonCode,
    ) : CycleActionResult
}

/**
 * Prekid aktivnog ciklusa i odbacivanje okvirnih ciklusa (T067, DB 5.9 `* → aborted`, `proposed → discarded`).
 * Svaka komanda je jedna Room transakcija kroz [TransitionRunner] (jedan audit red po izmenjenom entitetu);
 * ključ je deterministički (D102), pa dupli tap ili ponovljen pokušaj vraća sačuvan rezultat.
 *
 * Nema sata: [now] i [today] dolaze od pozivaoca (`AppClock`).
 */
class CycleLifecycleRepository(
    private val db: TreningDatabase,
) {
    private val cycles = db.cycleDao()
    private val macrocycles = db.macrocycleDao()
    private val plans = db.planDao()
    private val injury = db.injuryDao()
    private val sessions = db.sessionDao()
    private val audit = db.auditDao()
    private val runner = TransitionRunner(db)

    /**
     * Prekida ciklus: `aborted`, marker aktivnosti se skida, `end_date` je danas (ne pre početka). Otvoren
     * predlog plana i otvoren predlog prelazne faze tog ciklusa se zatvaraju, jer se nikad neće primeniti.
     * Sesije u toku se zatvaraju kao delimične. [expectedVersion] je `cycle.version` koji je ekran prikazao.
     */
    suspend fun abort(
        cycleId: Long,
        expectedVersion: Int,
        now: Instant,
        today: LocalDate,
    ): CycleActionResult {
        val cycle = cycles.cycle(cycleId) ?: return CycleActionResult.Missing
        val command =
            TransitionCommand(
                idempotencyKey = TransitionKeys.abortCycle(cycleId, expectedVersion),
                name = "Cycle.abort",
                machine = Machine.CYCLE,
                entityId = cycleId,
                expectedVersion = expectedVersion,
                event = Events.Cycle.ABORT,
                source = ChangeSource.USER,
                occurredAt = now,
                localDate = today,
            )
        val stored =
            try {
                runner.run(
                    command = command,
                    load = { cycles.cycle(cycleId)?.let { VersionedState(State(it.status.code), it.version) } },
                    update = { to, expected ->
                        val status = checkNotNull(fromCode<CycleStatus>(to.code)) { "Nepoznato stanje ${to.code}" }
                        cycles.updateCycleState(
                            id = cycleId,
                            version = expected,
                            status = status,
                            activeMarker = EntityMarkers.activeCycle(status),
                            planMarker = EntityMarkers.planCycle(status),
                            endDate = cycle.startDate?.let { maxOf(it, today) } ?: today,
                        )
                    },
                    effects = { closeOpenProposals(cycleId, now) + closeInProgressSessions(cycleId, now) },
                )
            } catch (_: StaleStateException) {
                return CycleActionResult.Stale
            }
        return if (stored.status == CommandStatus.APPLIED) {
            CycleActionResult.Applied(audit.planDaysClosedByCycleAbort(stored.id, SESSION_CLOSED_EVENT))
        } else {
            CycleActionResult.NotAllowed(stored.reasonCode ?: ReasonCode.TRANSITION_NOT_ALLOWED)
        }
    }

    private suspend fun closeInProgressSessions(
        cycleId: Long,
        now: Instant,
    ): List<AuditedChange> =
        sessions.sessionsOfCycle(cycleId).filter { it.status == SessionStatus.IN_PROGRESS }.map { session ->
            check(
                sessions.transitionSession(
                    id = session.id,
                    expectedVersion = session.version,
                    status = SessionStatus.PARTIAL,
                    endedAt = now,
                    endReason = SessionEndReason.USER_STOP,
                    skipReason = null,
                    now = now,
                ) == 1,
            )
            AuditedChange(
                AuditEntity.SESSION,
                session.id,
                SESSION_CLOSED_EVENT,
                from = State(SessionStatus.IN_PROGRESS.code),
                to = State(SessionStatus.PARTIAL.code),
                details = AuditDetails.of { id("cycle_id", cycleId) },
            )
        }

    private suspend fun closeOpenProposals(
        cycleId: Long,
        now: Instant,
    ): List<AuditedChange> {
        val changes = mutableListOf<AuditedChange>()
        plans.openProposal(cycleId)?.let { proposal ->
            check(
                db.todayDao().closePlanVersion(
                    proposal.id,
                    proposal.version,
                    DecisionStatus.OBSOLETE,
                    now,
                    ChangeSource.SYSTEM,
                ) ==
                    1,
            )
            changes +=
                AuditedChange(
                    AuditEntity.PLAN_VERSION,
                    proposal.id,
                    "plan_version_obsolete",
                    from = State(DecisionStatus.PROPOSED.code),
                    to = State(DecisionStatus.OBSOLETE.code),
                    details = AuditDetails.of { id("cycle_id", cycleId) },
                )
        }
        injury.openRecoveryPhase(cycleId)?.let { phase ->
            check(
                db.todayDao().closeRecoveryPhase(
                    phase.id,
                    phase.version,
                    RecoveryStatus.CANCELLED,
                    now,
                    ChangeSource.SYSTEM,
                ) ==
                    1,
            )
            changes +=
                AuditedChange(
                    AuditEntity.RECOVERY_PHASE,
                    phase.id,
                    "recovery_phase_cancelled",
                    from = State(RecoveryStatus.PROPOSED.code),
                    to = State(RecoveryStatus.CANCELLED.code),
                    details = AuditDetails.of { id("cycle_id", cycleId) },
                )
        }
        return changes
    }

    /**
     * Odbacuje okvirni ciklus [cycleId] i sve okvirne cikluse posle njega kroz **novu potvrđenu reviziju makrociklusa**
     * (korisnički izbor, `user_choice`): ciklusi postaju `discarded`, revizija ima samo preostale cikluse, a
     * makrociklus pokazuje na nju. Prošlost i ciklusi koji su počeli se ne diraju. [expectedVersion] je
     * `cycle.version` prvog odbačenog ciklusa kako ga je ekran prikazao.
     */
    suspend fun discardProvisional(
        cycleId: Long,
        expectedVersion: Int,
        now: Instant,
        today: LocalDate,
    ): CycleActionResult =
        try {
            db.withTransaction { discardInTransaction(cycleId, expectedVersion, now, today) }
        } catch (_: StaleStateException) {
            CycleActionResult.Stale
        } catch (_: ConcurrentChange) {
            CycleActionResult.Stale
        } catch (refused: Refused) {
            CycleActionResult.NotAllowed(refused.reason)
        }

    private suspend fun discardInTransaction(
        cycleId: Long,
        expectedVersion: Int,
        now: Instant,
        today: LocalDate,
    ): CycleActionResult {
        val key = TransitionKeys.discardProvisionalCycle(cycleId, expectedVersion)
        if (audit.stateTransitionByKey(key) != null) return CycleActionResult.Applied()

        val cycle = cycles.cycle(cycleId) ?: return CycleActionResult.Missing
        if (cycle.version != expectedVersion) return CycleActionResult.Stale
        val macrocycle = macrocycles.macrocycle(cycle.macrocycleId)?.takeIf { it.activeMarker != null }
        val current = macrocycle?.let { macrocycles.currentRevision(it.id) }
        if (macrocycle == null ||
            current == null
        ) {
            return CycleActionResult.NotAllowed(ReasonCode.TRANSITION_NOT_ALLOWED)
        }

        val planned = plannedOf(current)
        val provisional = planned.firstOrNull { it.ordinal == cycle.sequenceNo }?.provisional ?: (cycle.sequenceNo > 1)
        val alive = cycles.plannedCyclesOf(macrocycle.id)
        val tail = alive.filter { it.sequenceNo >= cycle.sequenceNo }
        val remaining = alive.filter { it.sequenceNo < cycle.sequenceNo }
        if (cycle.status != CycleStatus.PROPOSED || !provisional || remaining.isEmpty()) {
            return CycleActionResult.NotAllowed(ReasonCode.TRANSITION_NOT_ALLOWED)
        }
        if (tail.any { it.status != CycleStatus.PROPOSED }) {
            return CycleActionResult.NotAllowed(ReasonCode.GUARD_CYCLE_IN_PROGRESS)
        }

        val related = mutableListOf<AuditedChange>()
        macrocycles.openRevision(macrocycle.id)?.let { open ->
            check(macrocycles.decideRevision(open.id, open.version, DecisionStatus.OBSOLETE, null, now) == 1)
            related +=
                AuditedChange(
                    AuditEntity.MACROCYCLE_REVISION,
                    open.id,
                    "macrocycle_revision_superseded",
                    from = State(DecisionStatus.PROPOSED.code),
                    to = State(DecisionStatus.OBSOLETE.code),
                )
        }

        val last = remaining.last()
        val plannedEnd = last.endDate ?: last.plannedEndDate
        val revisionId =
            macrocycles.insertMacrocycleRevision(
                current.discarding(
                    revisionNo = macrocycles.nextRevisionNo(macrocycle.id),
                    kept = planned.filter { it.ordinal < cycle.sequenceNo },
                    plannedEnd = plannedEnd,
                    basedOn = macrocycle.version,
                    now = now,
                ),
            )
        val command =
            TransitionCommand(
                idempotencyKey = key,
                name = "MacrocycleRevision.discardProvisional",
                machine = Machine.MACROCYCLE_REVISION,
                entityId = revisionId,
                expectedVersion = FIRST_VERSION,
                event = Events.Proposal.CONFIRM,
                source = ChangeSource.USER,
                occurredAt = now,
                localDate = today,
            )
        val stored =
            runner.run(
                command = command,
                load = {
                    macrocycles
                        .macrocycleRevision(
                            revisionId,
                        )?.let { VersionedState(State(it.status.code), it.version) }
                },
                guards = { GuardContext(basedOnCurrent = true) },
                update = {
                    _,
                    expected,
                    ->
                    macrocycles.decideRevision(revisionId, expected, DecisionStatus.CONFIRMED, null, now)
                },
                effects = {
                    related + applyDiscard(macrocycle, revisionId, plannedEnd, tail)
                },
            )
        // Odbijanje poništava i upisanu reviziju: cela transakcija se vraća.
        if (stored.status !=
            CommandStatus.APPLIED
        ) {
            throw Refused(stored.reasonCode ?: ReasonCode.TRANSITION_NOT_ALLOWED)
        }
        return CycleActionResult.Applied()
    }

    private suspend fun applyDiscard(
        macrocycle: MacrocycleEntity,
        revisionId: Long,
        plannedEnd: LocalDate,
        tail: List<CycleEntity>,
    ): List<AuditedChange> {
        if (macrocycles.setCurrentRevision(macrocycle.id, macrocycle.version, revisionId, plannedEnd) != 1) {
            throw ConcurrentChange()
        }
        val details = AuditDetails.of { id("macrocycle_revision_id", revisionId) }
        val discarded =
            tail.map { cycle ->
                val allowed = transition(Machine.CYCLE, State(cycle.status.code), Events.Cycle.DISCARD, GuardContext())
                check(allowed is TransitionResult.Allowed) { "Odbacivanje ciklusa ${cycle.id} nije dozvoljeno" }
                val updated =
                    cycles.updateCycleState(
                        id = cycle.id,
                        version = cycle.version,
                        status = CycleStatus.DISCARDED,
                        activeMarker = EntityMarkers.activeCycle(CycleStatus.DISCARDED),
                        planMarker = EntityMarkers.planCycle(CycleStatus.DISCARDED),
                    )
                if (updated != 1) throw ConcurrentChange()
                AuditedChange(
                    AuditEntity.CYCLE,
                    cycle.id,
                    "cycle_discarded",
                    from = State(CycleStatus.PROPOSED.code),
                    to = State(CycleStatus.DISCARDED.code),
                    reason = ReasonCode.USER_CHOICE,
                    details = details,
                )
            }
        return discarded +
            AuditedChange(
                AuditEntity.MACROCYCLE,
                macrocycle.id,
                "macrocycle_revision_applied",
                reason = ReasonCode.USER_CHOICE,
                details = details,
            )
    }

    private fun plannedOf(revision: MacrocycleRevisionEntity) =
        try {
            decodePlannedCycles(revision.plannedCyclesJson)
        } catch (_: SerializationException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        }

    /** Nova revizija: iste vrednosti kao važeća, bez odbačenih ciklusa, `user_choice`, još nepotvrđena. */
    private fun MacrocycleRevisionEntity.discarding(
        revisionNo: Int,
        kept: List<PlannedCycle>,
        plannedEnd: LocalDate,
        basedOn: Int,
        now: Instant,
    ): MacrocycleRevisionEntity =
        copy(
            id = 0,
            revisionNo = revisionNo,
            status = DecisionStatus.PROPOSED,
            reasonCode = ReasonCode.USER_CHOICE,
            source = ChangeSource.USER,
            plannedEndDate = plannedEnd,
            plannedCyclesJson = if (kept.isEmpty()) "[]" else kept.toPlannedCyclesJson(),
            explanation = DISCARD_EXPLANATION,
            basedOnVersion = basedOn,
            openMarker = EntityMarkers.openProposal(DecisionStatus.PROPOSED),
            proposedAt = now,
            decidedAt = null,
            version = FIRST_VERSION,
        )

    /** Uslovni upis nije pogodio red: neko je promenio makrociklus ili ciklus; cela transakcija se poništava. */
    private class ConcurrentChange : RuntimeException("Stanje se promenilo")

    /** Mašina stanja je odbila potvrdu revizije; poništava transakciju. */
    private class Refused(
        val reason: ReasonCode,
    ) : RuntimeException("Odbijeno")

    private companion object {
        const val SESSION_CLOSED_EVENT = "session_closed_by_cycle_abort"
        const val FIRST_VERSION = 1
        const val DISCARD_EXPLANATION = "Okvirni ciklusi su odbačeni po tvom izboru. Prošlost se ne menja."
    }
}
