package dev.trening.engine.state

import dev.trening.engine.model.Coded
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestBatteryStatus

// Tabele prelaza (DB 5.9, TECH 5.3). Svaka masina je skup stanja + lista pravila
// `dogadjaj, iz -> u, efekti, guard`; `transition` samo trazi prvo pravilo koje odgovara.

/** Guard vraca razlog odbijanja ili `null` kad prolazi. */
internal typealias Guard = (GuardContext) -> ReasonCode?

/** `to == null` znaci da stanje ostaje isto (npr. izmena posmatranja dok baterija nije zakljucana). */
internal class Rule(
    val event: Event,
    val from: Set<String>,
    val to: String?,
    val effects: List<Effect> = emptyList(),
    val guard: Guard? = null,
)

/** `closed`: stanje -> razlog kad dogadjaj nema pravilo (zatvorena sesija, zakljucana baterija). */
internal class MachineSpec(
    val states: List<String>,
    val rules: List<Rule>,
    val closed: Map<String, ReasonCode> = emptyMap(),
)

/** Uvid u tabele (za UI ponude akcija, `TransitionRunner` i testove). */
object TransitionTables {
    /** Sva stanja masine, redom iz DB enum-a. */
    fun states(machine: Machine): List<State> = spec(machine).states.map(::State)

    /** Svi dogadjaji koje masina poznaje. */
    fun events(machine: Machine): List<Event> = spec(machine).rules.map { it.event }.distinct()

    /** Dogadjaji koji imaju pravilo u datom stanju (guard se ne proverava). */
    fun eventsFrom(
        machine: Machine,
        state: State,
    ): List<Event> =
        spec(machine)
            .rules
            .filter { state.code in it.from }
            .map { it.event }
            .distinct()

    /** Moguca ciljna stanja iz datog stanja (bez obzira na guard-ove). */
    fun targetsFrom(
        machine: Machine,
        state: State,
    ): Set<State> =
        spec(machine)
            .rules
            .filter { state.code in it.from }
            .map { State(it.to ?: state.code) }
            .toSet()

    internal fun spec(machine: Machine): MachineSpec =
        when (machine) {
            Machine.MACROCYCLE -> MACROCYCLE
            Machine.CYCLE -> CYCLE
            Machine.SESSION -> SESSION
            Machine.PLAN_VERSION -> PLAN_VERSION
            Machine.TRAINING_MAX_REVISION -> TRAINING_MAX_REVISION
            Machine.PHASE_DECISION -> PHASE_DECISION
            Machine.MACROCYCLE_REVISION -> MACROCYCLE_REVISION
            Machine.ACCESSORY_PROGRESS -> ACCESSORY_PROGRESS
            Machine.RECOVERY_PHASE -> RECOVERY_PHASE
            Machine.INJURY_STATE -> INJURY
            Machine.TEST_BATTERY -> TEST_BATTERY
        }
}

// --- pomocno ---

private fun codes(vararg values: Coded): Set<String> = values.map { it.code }.toSet()

private fun check(vararg checks: Pair<Boolean, ReasonCode>): ReasonCode? = checks.firstOrNull { !it.first }?.second

private val noRunningCycle: Guard = { check(!it.cycleInProgress to ReasonCode.GUARD_CYCLE_IN_PROGRESS) }

private val basedOnCurrent: Guard = { check(it.basedOnCurrent to ReasonCode.GUARD_STALE_BASIS) }

private val needsConfirmation: Guard = { check(it.userConfirmed to ReasonCode.GUARD_CONFIRMATION_MISSING) }

/** Ciklus sme u `training` samo uz zakljucanu bateriju i potvrdjen baseline, ili eksplicitnu izvedenu/prenetu bazu. */
private val trainingBase: Guard = {
    check((it.explicitBase || (it.batteryLocked && it.baselineConfirmed)) to ReasonCode.GUARD_BASELINE_MISSING)
}

/** Retest samo uz `evaluateRetestReadiness` koji nije odlaganje ni bridge (TECH 5.3). */
private val retestReady: Guard = {
    when (it.retestReadiness) {
        RetestReadiness.STANDARD, RetestReadiness.SUBMAXIMAL, RetestReadiness.PARTIAL -> null
        RetestReadiness.BRIDGE -> ReasonCode.BRIDGE_ENTRY
        RetestReadiness.DEFER, null -> ReasonCode.RETEST_DEFERRED
    }
}

// --- makrociklus ---

/** `draft -> active`: potvrdjena revizija i prvi ciklus postoje. */
private val macrocycleReady: Guard = {
    check((it.macrocycleRevisionConfirmed && it.firstCycleExists) to ReasonCode.GUARD_MACROCYCLE_NOT_READY)
}

private val MACROCYCLE =
    MachineSpec(
        states = MacrocycleStatus.entries.map { it.code },
        rules =
            listOf(
                Rule(
                    Events.Macrocycle.ACTIVATE,
                    codes(MacrocycleStatus.DRAFT),
                    MacrocycleStatus.ACTIVE.code,
                    listOf(Effects.SET_ACTIVE_MARKER),
                    guard = macrocycleReady,
                ),
                Rule(
                    Events.Macrocycle.BEGIN_REVIEW,
                    codes(MacrocycleStatus.ACTIVE),
                    MacrocycleStatus.REVIEW.code,
                    guard = noRunningCycle,
                ),
                Rule(
                    Events.Macrocycle.RESUME,
                    codes(MacrocycleStatus.REVIEW),
                    MacrocycleStatus.ACTIVE.code,
                ) { check(it.macrocycleRevisionConfirmed to ReasonCode.GUARD_MACROCYCLE_NOT_READY) },
                Rule(
                    Events.Macrocycle.COMPLETE,
                    codes(MacrocycleStatus.REVIEW),
                    MacrocycleStatus.COMPLETED.code,
                    listOf(Effects.CLEAR_ACTIVE_MARKER),
                    noRunningCycle,
                ),
                // `archived` je rucno; nacrt i zavrsen makrociklus nemaju aktivan marker
                Rule(
                    Events.Macrocycle.ARCHIVE,
                    codes(MacrocycleStatus.DRAFT, MacrocycleStatus.COMPLETED),
                    MacrocycleStatus.ARCHIVED.code,
                    guard = noRunningCycle,
                ),
                Rule(
                    Events.Macrocycle.ARCHIVE,
                    codes(MacrocycleStatus.REVIEW),
                    MacrocycleStatus.ARCHIVED.code,
                    listOf(Effects.CLEAR_ACTIVE_MARKER),
                    noRunningCycle,
                ),
            ),
    )

// --- ciklus ---

/** Stanja u kojima ciklus radi; iz njih se ulazi u bridge/pauzu/procenu i izlazi nazad. */
private val CYCLE_RUNNING =
    codes(
        CycleStatus.TESTING,
        CycleStatus.CALIBRATING,
        CycleStatus.TRAINING,
        CycleStatus.DELOAD,
        CycleStatus.TAPER,
        CycleStatus.RETESTING,
    )

private val CYCLE_HELPER = codes(CycleStatus.BRIDGE, CycleStatus.PAUSED, CycleStatus.ASSESSMENT_REQUIRED)

private val startTesting: Guard = {
    check(
        !it.otherCycleActive to ReasonCode.GUARD_ACTIVE_CYCLE_EXISTS,
        it.batteryExists to ReasonCode.GUARD_BATTERY_MISSING,
    )
}

/** Pomocna faza (bridge/pauza/procena): iz aktivnog stanja cuva indeks sablona, izmedju pomocnih ne. */
private fun helperEntry(
    event: Event,
    to: CycleStatus,
): List<Rule> =
    listOf(
        Rule(event, CYCLE_RUNNING, to.code, listOf(Effects.KEEP_TEMPLATE_INDEX)),
        Rule(event, CYCLE_HELPER - to.code, to.code),
    )

/** Povratak iz pomocne faze traje tek kad su kriterijumi ispunjeni; `training` trazi i bazu. */
private fun resume(
    event: Event,
    to: CycleStatus,
    extra: Guard? = null,
): Rule =
    Rule(event, CYCLE_HELPER, to.code, listOf(Effects.RESTORE_TEMPLATE_INDEX)) {
        check(it.criteriaMet to ReasonCode.GUARD_CRITERIA_UNMET) ?: extra?.invoke(it)
    }

private val CYCLE =
    MachineSpec(
        states = CycleStatus.entries.map { it.code },
        rules =
            listOf(
                Rule(
                    Events.Cycle.START_TESTING,
                    codes(CycleStatus.PROPOSED),
                    CycleStatus.TESTING.code,
                    listOf(Effects.SET_ACTIVE_MARKER),
                    startTesting,
                ),
                Rule(
                    Events.Cycle.START_CALIBRATING,
                    codes(CycleStatus.PROPOSED),
                    CycleStatus.CALIBRATING.code,
                    listOf(Effects.SET_ACTIVE_MARKER),
                    startTesting,
                ),
                Rule(
                    Events.Cycle.DISCARD,
                    codes(CycleStatus.PROPOSED),
                    CycleStatus.DISCARDED.code,
                    listOf(Effects.CLEAR_PLAN_MARKER),
                ),
                Rule(
                    Events.Cycle.BEGIN_TRAINING,
                    codes(CycleStatus.TESTING, CycleStatus.CALIBRATING),
                    CycleStatus.TRAINING.code,
                    guard = trainingBase,
                ),
                Rule(Events.Cycle.START_DELOAD, codes(CycleStatus.TRAINING), CycleStatus.DELOAD.code),
                Rule(Events.Cycle.END_DELOAD, codes(CycleStatus.DELOAD), CycleStatus.TRAINING.code),
                Rule(
                    Events.Cycle.START_TAPER,
                    codes(CycleStatus.TRAINING, CycleStatus.DELOAD),
                    CycleStatus.TAPER.code,
                ),
                Rule(
                    Events.Cycle.START_RETEST,
                    codes(CycleStatus.TRAINING, CycleStatus.DELOAD, CycleStatus.TAPER),
                    CycleStatus.RETESTING.code,
                    guard = retestReady,
                ),
                Rule(
                    Events.Cycle.COMPLETE,
                    codes(CycleStatus.RETESTING),
                    CycleStatus.COMPLETED.code,
                    listOf(Effects.CLEAR_ACTIVE_MARKER),
                ),
            ) +
                helperEntry(Events.Cycle.ENTER_BRIDGE, CycleStatus.BRIDGE) +
                helperEntry(Events.Cycle.PAUSE, CycleStatus.PAUSED) +
                helperEntry(Events.Cycle.REQUIRE_ASSESSMENT, CycleStatus.ASSESSMENT_REQUIRED) +
                listOf(
                    resume(Events.Cycle.RESUME_TESTING, CycleStatus.TESTING),
                    resume(Events.Cycle.RESUME_CALIBRATING, CycleStatus.CALIBRATING),
                    resume(Events.Cycle.RESUME_TRAINING, CycleStatus.TRAINING, trainingBase),
                    resume(Events.Cycle.RESUME_DELOAD, CycleStatus.DELOAD),
                    resume(Events.Cycle.RESUME_TAPER, CycleStatus.TAPER),
                    resume(Events.Cycle.RESUME_RETESTING, CycleStatus.RETESTING, retestReady),
                    Rule(
                        Events.Cycle.ABORT,
                        CYCLE_RUNNING + CYCLE_HELPER,
                        CycleStatus.ABORTED.code,
                        listOf(Effects.CLEAR_ACTIVE_MARKER),
                    ),
                ),
    )

// --- sesija ---

private val SESSION_OPEN = codes(SessionStatus.PLANNED, SessionStatus.READY, SessionStatus.ADJUSTED)

private val SESSION =
    MachineSpec(
        states = SessionStatus.entries.map { it.code },
        rules =
            listOf(
                Rule(Events.Session.MARK_READY, codes(SessionStatus.PLANNED), SessionStatus.READY.code),
                Rule(
                    Events.Session.ADJUST,
                    codes(SessionStatus.PLANNED, SessionStatus.READY),
                    SessionStatus.ADJUSTED.code,
                ),
                // regenerisan neodradjen snapshot; zatvorena sesija se ne vraca (`closed` ispod)
                Rule(
                    Events.Session.RESET,
                    codes(SessionStatus.READY, SessionStatus.ADJUSTED),
                    SessionStatus.PLANNED.code,
                ),
                Rule(Events.Session.START, SESSION_OPEN, SessionStatus.IN_PROGRESS.code),
                Rule(Events.Session.COMPLETE, codes(SessionStatus.IN_PROGRESS), SessionStatus.COMPLETED.code),
                Rule(Events.Session.FINISH_PARTIAL, codes(SessionStatus.IN_PROGRESS), SessionStatus.PARTIAL.code),
                Rule(
                    Events.Session.SKIP,
                    SESSION_OPEN,
                    SessionStatus.SKIPPED.code,
                    listOf(Effects.RECORD_SKIP_REASON),
                ) { check((it.skipReason != null) to ReasonCode.GUARD_SKIP_REASON_MISSING) },
            ),
        closed =
            codes(SessionStatus.COMPLETED, SessionStatus.PARTIAL, SessionStatus.SKIPPED)
                .associateWith { ReasonCode.GUARD_SESSION_CLOSED },
    )

// --- predlozi ---

/** `plan_version`, `training_max_revision`, `phase_decision`, `macrocycle_revision`, `accessory_progress`. */
private fun proposal(applyEffect: Effect): MachineSpec {
    val open = codes(DecisionStatus.PROPOSED)
    val release = listOf(Effects.CLEAR_OPEN_MARKER)
    return MachineSpec(
        states = DecisionStatus.entries.map { it.code },
        rules =
            listOf(
                Rule(
                    Events.Proposal.CONFIRM,
                    open,
                    DecisionStatus.CONFIRMED.code,
                    release + applyEffect,
                    basedOnCurrent,
                ),
                Rule(Events.Proposal.REJECT, open, DecisionStatus.REJECTED.code, release),
                Rule(Events.Proposal.EXPIRE, open, DecisionStatus.EXPIRED.code, release),
                Rule(Events.Proposal.SUPERSEDE, open, DecisionStatus.OBSOLETE.code, release),
            ),
    )
}

private val PLAN_VERSION = proposal(Effects.APPLY_REVISION)
private val TRAINING_MAX_REVISION = proposal(Effects.APPLY_TRAINING_MAX)
private val PHASE_DECISION = proposal(Effects.APPLY_PHASE_DECISION)
private val MACROCYCLE_REVISION = proposal(Effects.APPLY_MACROCYCLE_REVISION)
private val ACCESSORY_PROGRESS = proposal(Effects.APPLY_ACCESSORY_PROGRESS)

/** `recovery_phase` ima svoj `recovery_status` (DB 2.2): potvrda = `scheduled`, istek/zamena = `cancelled`. */
private val RECOVERY_PHASE =
    MachineSpec(
        states = RecoveryStatus.entries.map { it.code },
        rules =
            listOf(
                Rule(
                    Events.Proposal.CONFIRM,
                    codes(RecoveryStatus.PROPOSED),
                    RecoveryStatus.SCHEDULED.code,
                    listOf(Effects.CLEAR_OPEN_MARKER),
                    basedOnCurrent,
                ),
                Rule(
                    Events.Proposal.REJECT,
                    codes(RecoveryStatus.PROPOSED),
                    RecoveryStatus.REJECTED.code,
                    listOf(Effects.CLEAR_OPEN_MARKER),
                ),
                Rule(
                    Events.Proposal.EXPIRE,
                    codes(RecoveryStatus.PROPOSED),
                    RecoveryStatus.CANCELLED.code,
                    listOf(Effects.CLEAR_OPEN_MARKER),
                ),
                Rule(
                    Events.Proposal.SUPERSEDE,
                    codes(RecoveryStatus.PROPOSED),
                    RecoveryStatus.CANCELLED.code,
                    listOf(Effects.CLEAR_OPEN_MARKER),
                ),
                Rule(Events.Recovery.START, codes(RecoveryStatus.SCHEDULED), RecoveryStatus.ACTIVE.code),
                Rule(Events.Recovery.COMPLETE, codes(RecoveryStatus.ACTIVE), RecoveryStatus.COMPLETED.code),
                Rule(
                    Events.Recovery.CANCEL,
                    codes(RecoveryStatus.SCHEDULED, RecoveryStatus.ACTIVE),
                    RecoveryStatus.CANCELLED.code,
                ),
                Rule(
                    Events.Recovery.MERGE,
                    codes(RecoveryStatus.PROPOSED, RecoveryStatus.SCHEDULED, RecoveryStatus.ACTIVE),
                    RecoveryStatus.MERGED.code,
                    listOf(Effects.CLEAR_OPEN_MARKER, Effects.LINK_MERGED_INTO),
                ),
            ),
    )

// --- povreda ---

private val INJURY_LIVE = codes(InjuryStatus.ACTIVE, InjuryStatus.PAUSED, InjuryStatus.ASSESSMENT_REQUIRED)

/** Poostravanje je uvek dozvoljeno; ublazavanje (pauza, kraj, povratak sa procene) trazi potvrdu i kriterijume. */
private val INJURY =
    MachineSpec(
        states = InjuryStatus.entries.map { it.code },
        rules =
            listOf(
                Rule(
                    Events.Injury.PAUSE,
                    codes(InjuryStatus.ACTIVE),
                    InjuryStatus.PAUSED.code,
                    guard = needsConfirmation,
                ),
                Rule(Events.Injury.RESUME, codes(InjuryStatus.PAUSED), InjuryStatus.ACTIVE.code),
                Rule(
                    Events.Injury.REQUIRE_ASSESSMENT,
                    codes(InjuryStatus.ACTIVE, InjuryStatus.PAUSED),
                    InjuryStatus.ASSESSMENT_REQUIRED.code,
                ),
                Rule(
                    Events.Injury.CONFIRM_ACTIVE,
                    codes(InjuryStatus.ASSESSMENT_REQUIRED),
                    InjuryStatus.ACTIVE.code,
                    guard = needsConfirmation,
                ),
                Rule(
                    Events.Injury.RESOLVE,
                    INJURY_LIVE,
                    InjuryStatus.RESOLVED.code,
                    listOf(Effects.CLEAR_ACTIVE_MARKER, Effects.STAMP_RESOLVED),
                ) {
                    check(
                        it.userConfirmed to ReasonCode.GUARD_CONFIRMATION_MISSING,
                        it.criteriaMet to ReasonCode.GUARD_CRITERIA_UNMET,
                    )
                },
            ),
    )

// --- baterija testova ---

private val BATTERY_OPEN = codes(TestBatteryStatus.PLANNED, TestBatteryStatus.IN_PROGRESS)

private val TEST_BATTERY =
    MachineSpec(
        states = TestBatteryStatus.entries.map { it.code },
        rules =
            listOf(
                Rule(Events.TestBattery.START, codes(TestBatteryStatus.PLANNED), TestBatteryStatus.IN_PROGRESS.code),
                // izmena posmatranja ostaje u istom stanju; posle `locked` pravila nema (`closed`)
                Rule(Events.TestBattery.EDIT_OBSERVATION, BATTERY_OPEN, null),
                Rule(
                    Events.TestBattery.LOCK,
                    codes(TestBatteryStatus.IN_PROGRESS),
                    TestBatteryStatus.LOCKED.code,
                    listOf(Effects.LOCK_OBSERVATIONS),
                ),
                Rule(Events.TestBattery.CANCEL, BATTERY_OPEN, TestBatteryStatus.CANCELLED.code),
            ),
        closed = mapOf(TestBatteryStatus.LOCKED.code to ReasonCode.GUARD_BATTERY_LOCKED),
    )
