# T023 — State machines & guards

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009
**Covers:** TECH §5.3, §10.4 (state-machine property); DB §2.2, §5.9; PRD F21.2; D92, D93

## What to build
`state/`: pure transition tables and `transition(machine, state, event, guards)`, replacing T009's stub. It returns `Allowed(to, effects)` or `Rejected(reasonCode)`. Machines:
- macrocycle;
- cycle, with the full DB §2.2 status set;
- session;
- proposals: `plan_version`, `training_max_revision`, `phase_decision`, `recovery_phase`, `accessory_progress`, `macrocycle_revision` (`proposed → confirmed / rejected / expired / obsolete`);
- `injury_state`;
- `test_battery`.

## Context for the agent
- Guards from DB §5.9:
  - **Cycle:** no `training` without a locked battery and a confirmed baseline, unless there is an explicit derived or carried-over base, or the cycle goes to `bridge`. `bridge` / `paused` / `assessment_required` keep the template index.
  - **Macrocycle:** can't go to `completed` while a cycle is still running.
  - **Session:** `skipped` needs a `skip_reason`; a closed session never goes back to `planned`.
  - **Injury:** `resolved` needs confirmation and met criteria; tightening is always allowed.
  - **Test battery:** no edits after `locked`.
- Pure engine: no I/O. Running a transition in a DB transaction with idempotency and audit is T051.

## Acceptance criteria
- [x] Table tests for every allowed and rejected edge in DB §5.9, including each guard.
- [x] Property test (Kotest, fixed seed): random event sequences never reach a state outside the graph (TECH §10.4).
- [x] Rejections carry a `ReasonCode`.
- [x] Kover ≥ 90%.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T023-state-machines-guards

**Built (`android/engine/src/main/kotlin/dev/trening/engine/state/`):**
- `Transition.kt`: `transition(machine, state, event, guards)` (replaces the T009 stub). `TransitionTables.kt`: one `MachineSpec` per `Machine` (states from the DB enums + rules `event, from -> to, effects, guard`), plus the public `TransitionTables.states/events/eventsFrom/targetsFrom` for UI action offers and T051. `StateEvents.kt`: `Events.<Machine>.*` and `Effects.*` constants (stable codes). `StateModels.kt`: `GuardContext` extended (`batteryExists`, `otherCycleActive`, `macrocycleRevisionConfirmed`, `firstCycleExists`, `basedOnCurrent`, `retestReadiness`); `State`/`Event`/`Effect` stay string value classes.
- Machines: macrocycle, cycle (full DB 2.2 set), session, the five `decision_status` proposals, `recovery_phase` (own `recovery_status`), `injury_state`, `test_battery`.
- `ReasonCode`: 12 rejection codes appended (`transition_not_allowed`, `guard_*`). Serbian text for them is still T036's job.

**Extension points:** T051 `TransitionRunner` maps `Allowed.effects` to DB writes (marker clearing, `apply_*`, `keep/restore_template_index`) and builds `GuardContext` from the DB; T024/UI use `TransitionTables.eventsFrom` to know which actions exist (guards still decide). Resume from bridge/pause/assessment is one event per target (`resume_<status>`).

**Decisions:** D149-engine.

**Deviations:** `recovery_phase` uses DB `recovery_status` (confirm -> `scheduled`, expire/supersede -> `cancelled`), not `decision_status` as the ticket text implies. Extra edges beyond DB 5.9 (all in D149): `deload -> training`, retest also from `training`, macrocycle `review -> active`, session `reset`, injury `confirm_active`.

**Follow-ups:** T036: Serbian text for the 12 new `ReasonCode`s. T051: implement `StateReconciler`/runner on top of these tables and set `GuardContext` facts (`cycleInProgress` = a macrocycle cycle that is not `completed`/`aborted`/`discarded`).

**How to verify (from `android/`):** `./gradlew preCommit`. Tests: `state/TransitionTest` (reference graph from DB 5.9 written independently, every state x event, every guard), `state/TransitionPropertyTest` (Kotest, seed 20261117, 1000 random sequences), `EngineFacadeTest`.
