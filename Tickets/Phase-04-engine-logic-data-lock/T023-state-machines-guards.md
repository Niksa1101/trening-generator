# T023 — State machines & guards

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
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
- [ ] Table tests for every allowed and rejected edge in DB §5.9, including each guard.
- [ ] Property test (Kotest, fixed seed): random event sequences never reach a state outside the graph (TECH §10.4).
- [ ] Rejections carry a `ReasonCode`.
- [ ] Kover ≥ 90%.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T023-state-machines-guards
