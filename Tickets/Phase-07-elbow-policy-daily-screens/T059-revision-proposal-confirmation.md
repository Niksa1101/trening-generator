# T059 — Revision proposal & confirmation

**Phase:** 07 — Elbow policy & daily screens
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T018, T036, T051
**Covers:** TECH §5.4; DB §5.4 (all steps), §1.9; PRD F7.9, F13.1, F16.3, F21.2, F22.2 (one confirmation); D91, D102

## What to build
The generic plan-revision machinery that every change flow uses (TM, L/P phase, deload, settings, safety).

**`ProposeRevisionUseCase`** (DB §5.4 "Predlog"):
- takes an engine result and writes a new `plan_version` in status `proposed`, with `revision_no = max + 1`, `based_on_version`, `inputs_json`, hashes and `rule_config_id`;
- writes its weeks, days, blocks and items for days `>= effective_from`, plus `plan_version_training_max` and an adjustments summary;
- marks the previous open proposal of the same cycle `obsolete`.

**`ConfirmRevisionUseCase`** runs DB §5.4 steps 1–10 in **one transaction** (key `confirm:plan_version:{id}:v{version}`):
- supersedes the old current days `>= from` and makes the new days current;
- resets not-yet-started session snapshots;
- updates cycle and macrocycle dates;
- confirms the cause entity (phase decision, recovery phase, TM revision) in the same transaction;
- writes the audit log and state transition.

**Reject path:** the proposal becomes `rejected` and the plan stays; only a plan that passes the hard stop remains.

**Safety path:** confirmed immediately with `source = 'safety'`, no user step (used by T079).

**`effective_from`:** the first valid day `>= today` with no session in progress, completed, partial or skipped (DB §5.4).

**UI:** a "Potvrdi promenu" sheet with one confirmation, the reason text (T036) and a before → after summary. No double dialogs. A stale proposal shows "Stanje se promenilo" and the engine recomputes.

## Acceptance criteria
- [ ] Confirmation is all-or-nothing: an exception mid-way leaves the old plan intact (test).
- [ ] Started or checked items and past days are never changed; with a session in progress today, `effective_from` is tomorrow (tests).
- [ ] A double confirm is idempotent; a stale `based_on_version` → `rejected_stale` and a recompute prompt.
- [ ] Rejecting keeps the current plan.
- [ ] The sheet shows the reason and before → after with exactly one confirm action (Compose test).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T059-revision-proposal-confirmation

_(filled in by the agent when done)_
