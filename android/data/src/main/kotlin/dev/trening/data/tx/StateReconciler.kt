package dev.trening.data.tx

import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.StateTransitionEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.fromCode
import dev.trening.engine.state.Event
import dev.trening.engine.state.Events
import dev.trening.engine.state.GuardContext
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import java.time.Instant
import java.time.LocalDate

/**
 * Prelazi stanja koji zavise samo od datuma (DB 5.1, TECH 5.3), pre čitanja "Danas". Svaki ide kroz
 * [TransitionRunner] sa ključem `auto:…:{datum}` (D102), pa dvostruko pokretanje istog dana daje jedan prelaz i jedan
 * audit red. Uslovi se proveravaju unapred, da odbijanje guard-a ne piše red svaki dan.
 *
 * - `training → deload` (prva planirana deload nedelja), `deload → training` (kraj deloada) i `training → taper`;
 * - `training`/`deload`/`taper → retesting` na prvi dan retest nedelje (D187: bez bezbednosnog događaja i bez procene);
 * - makrociklus `active → review` kad nijedan ciklus nije u toku, a bar jedan je završen;
 * - otvoreni predlozi čija je osnova (`based_on_version` roditelja) promenjena postaju `expired`.
 *
 * Svaki korak je zaseban prelaz: pad između koraka ostavlja doslednu bazu, a sledeće pokretanje ga dovršava.
 */
class StateReconciler(
    private val db: TreningDatabase,
    private val runner: TransitionRunner = TransitionRunner(db),
) {
    /** Broj primenjenih prelaza (`applied`) pri jednom pokretanju. */
    suspend fun reconcile(
        on: LocalDate,
        now: Instant,
    ): Int = reconcileCycle(on, now) + reconcileMacrocycle(on, now) + expireStaleProposals(on, now)

    private suspend fun reconcileCycle(
        on: LocalDate,
        now: Instant,
    ): Int {
        val cycle = db.cycleDao().activeCycle() ?: return 0
        val day = db.planDao().currentPlanDay(cycle.id, on) ?: return 0
        val kind = db.planDao().currentPlanWeek(cycle.id, day.weekIndex)?.weekKind ?: return 0
        val (event, target) = cycleStep(cycle.status, kind) ?: return 0
        if (target == CycleStatus.RETESTING && retestBlocked()) return 0
        return applyCycle(cycle, event, target, on, now)
    }

    /** Retest se ne ulazi dok postoji nerešen bezbednosni događaj ili povreda čeka procenu (D187). */
    private suspend fun retestBlocked(): Boolean =
        db.injuryDao().unresolvedSafetyEventCount() > 0 ||
            db.todayDao().activeInjuries().any { it.status == InjuryStatus.ASSESSMENT_REQUIRED }

    private suspend fun applyCycle(
        cycle: CycleEntity,
        event: Event,
        target: CycleStatus,
        on: LocalDate,
        now: Instant,
    ): Int =
        attempt {
            runner.run(
                command =
                    command(
                        key = TransitionKeys.automatic(Machine.CYCLE, cycle.id, State(target.code), on),
                        machine = Machine.CYCLE,
                        entityId = cycle.id,
                        version = cycle.version,
                        event = event,
                        on = on,
                        now = now,
                    ),
                load = {
                    db.cycleDao().cycle(cycle.id)?.let { VersionedState(State(it.status.code), it.version) }
                },
                update = { to, expected ->
                    val status = checkNotNull(fromCode<CycleStatus>(to.code))
                    db.cycleDao().updateCycleState(
                        id = cycle.id,
                        version = expected,
                        status = status,
                        activeMarker = EntityMarkers.activeCycle(status),
                        planMarker = EntityMarkers.planCycle(status),
                    )
                },
                guards = {
                    // Datum je stigao u retest nedelju; dnevna spremnost se proverava na danu testa (T063, D175).
                    GuardContext(retestReadiness = RetestReadiness.STANDARD)
                },
            )
        }

    private suspend fun reconcileMacrocycle(
        on: LocalDate,
        now: Instant,
    ): Int {
        val macrocycle = db.macrocycleDao().activeMacrocycle() ?: return 0
        if (macrocycle.status != MacrocycleStatus.ACTIVE) return 0
        val cycles = db.cycleDao().cyclesOf(macrocycle.id)
        val inProgress = cycles.any { it.status !in FINISHED }
        val ended = cycles.any { it.status == CycleStatus.COMPLETED || it.status == CycleStatus.ABORTED }
        if (inProgress || !ended) return 0
        return attempt {
            runner.run(
                command =
                    command(
                        key = TransitionKeys.automatic(Machine.MACROCYCLE, macrocycle.id, State(REVIEW), on),
                        machine = Machine.MACROCYCLE,
                        entityId = macrocycle.id,
                        version = macrocycle.version,
                        event = Events.Macrocycle.BEGIN_REVIEW,
                        on = on,
                        now = now,
                    ),
                load = {
                    db.macrocycleDao().macrocycle(macrocycle.id)?.let {
                        VersionedState(State(it.status.code), it.version)
                    }
                },
                update = { to, expected ->
                    val status = checkNotNull(fromCode<MacrocycleStatus>(to.code))
                    db.macrocycleDao().updateMacrocycleState(
                        id = macrocycle.id,
                        version = expected,
                        status = status,
                        activeMarker = EntityMarkers.activeMacrocycle(status),
                    )
                },
                guards = { GuardContext(cycleInProgress = false) },
            )
        }
    }

    private suspend fun expireStaleProposals(
        on: LocalDate,
        now: Instant,
    ): Int {
        var applied = 0
        val cycle = db.cycleDao().activeCycle()
        if (cycle != null) {
            db.planDao().openProposal(cycle.id)?.takeIf { it.basedOnVersion != cycle.version }?.let { row ->
                applied +=
                    expire(Machine.PLAN_VERSION, row.id, row.version, on, now) { to, v ->
                        db.todayDao().closePlanVersion(row.id, v, decision(to), now, ChangeSource.SYSTEM)
                    }
            }
            db.injuryDao().openRecoveryPhase(cycle.id)?.takeIf { it.basedOnVersion != cycle.version }?.let { row ->
                applied +=
                    expire(Machine.RECOVERY_PHASE, row.id, row.version, on, now) { to, v ->
                        val status = checkNotNull(fromCode<RecoveryStatus>(to.code))
                        db.todayDao().closeRecoveryPhase(row.id, v, status, now, ChangeSource.SYSTEM)
                    }
            }
        }
        for (injury in db.todayDao().activeInjuries()) {
            for (row in db.injuryDao().openPhaseDecisions(injury.id).filter { it.basedOnVersion != injury.version }) {
                applied +=
                    expire(Machine.PHASE_DECISION, row.id, row.version, on, now) { to, v ->
                        db.todayDao().closePhaseDecision(row.id, v, decision(to), now, ChangeSource.SYSTEM)
                    }
            }
        }
        val macrocycle = db.macrocycleDao().activeMacrocycle()
        val revision = macrocycle?.let { db.macrocycleDao().openRevision(it.id) }
        if (macrocycle != null && revision != null && revision.basedOnVersion != macrocycle.version) {
            applied +=
                expire(Machine.MACROCYCLE_REVISION, revision.id, revision.version, on, now) { to, v ->
                    db.macrocycleDao().decideRevision(revision.id, v, decision(to), null, now)
                }
        }
        return applied
    }

    private suspend fun expire(
        machine: Machine,
        id: Long,
        version: Int,
        on: LocalDate,
        now: Instant,
        write: suspend (to: State, expected: Int) -> Int,
    ): Int =
        attempt {
            runner.run(
                command =
                    command(
                        key = TransitionKeys.automatic(machine, id, State(DecisionStatus.EXPIRED.code), on, version),
                        machine = machine,
                        entityId = id,
                        version = version,
                        event = Events.Proposal.EXPIRE,
                        on = on,
                        now = now,
                    ),
                load = { load(machine, id) },
                update = write,
            )
        }

    private suspend fun load(
        machine: Machine,
        id: Long,
    ): VersionedState? =
        when (machine) {
            Machine.PLAN_VERSION ->
                db
                    .planDao()
                    .planVersion(
                        id,
                    )?.let { VersionedState(State(it.status.code), it.version) }
            Machine.PHASE_DECISION ->
                db.injuryDao().phaseDecision(id)?.let { VersionedState(State(it.status.code), it.version) }
            Machine.RECOVERY_PHASE ->
                db.injuryDao().recoveryPhase(id)?.let { VersionedState(State(it.status.code), it.version) }
            Machine.MACROCYCLE_REVISION ->
                db.macrocycleDao().macrocycleRevision(id)?.let { VersionedState(State(it.status.code), it.version) }
            else -> null
        }

    private fun decision(to: State): DecisionStatus = checkNotNull(fromCode<DecisionStatus>(to.code))

    private fun command(
        key: String,
        machine: Machine,
        entityId: Long,
        version: Int,
        event: Event,
        on: LocalDate,
        now: Instant,
    ) = TransitionCommand(
        idempotencyKey = key,
        name = "Reconciler.${machine.code}.${event.code}",
        machine = machine,
        entityId = entityId,
        expectedVersion = version,
        event = event,
        source = ChangeSource.SYSTEM,
        occurredAt = now,
        localDate = on,
    )

    /** 1 ako je prelaz primenjen u ovom pozivu; zastarelo stanje ili odbijanje ostavlja izmenu za sledeće pokretanje. */
    private suspend fun attempt(block: suspend () -> StateTransitionEntity): Int =
        try {
            if (block().status == CommandStatus.APPLIED) 1 else 0
        } catch (stale: StaleStateException) {
            0
        }

    private companion object {
        const val REVIEW = "review"
        val FINISHED = setOf(CycleStatus.COMPLETED, CycleStatus.ABORTED, CycleStatus.DISCARDED)
        val DELOAD_WEEKS = setOf(WeekKind.DELOAD, WeekKind.LAKAT_DELOAD, WeekKind.REAKTIVNI_DELOAD)

        /** Događaj i ciljno stanje ciklusa za nedelju [kind] u stanju [status]; `null` = bez prelaza. */
        fun cycleStep(
            status: CycleStatus,
            kind: WeekKind,
        ): Pair<Event, CycleStatus>? =
            when {
                kind == WeekKind.RETEST && status in RETEST_FROM -> Events.Cycle.START_RETEST to CycleStatus.RETESTING
                status == CycleStatus.TRAINING && kind in DELOAD_WEEKS ->
                    Events.Cycle.START_DELOAD to
                        CycleStatus.DELOAD
                status == CycleStatus.TRAINING && kind == WeekKind.TAPER ->
                    Events.Cycle.START_TAPER to
                        CycleStatus.TAPER
                status == CycleStatus.DELOAD && kind == WeekKind.TRENING ->
                    Events.Cycle.END_DELOAD to
                        CycleStatus.TRAINING
                else -> null
            }

        val RETEST_FROM = setOf(CycleStatus.TRAINING, CycleStatus.DELOAD, CycleStatus.TAPER)
    }
}
