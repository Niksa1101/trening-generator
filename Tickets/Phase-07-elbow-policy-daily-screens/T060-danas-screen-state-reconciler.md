# T060 — Danas screen & state reconciler

**Phase:** 07 — Elbow policy & daily screens
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T017, T024, T034, T051
**Covers:** PRD F4.1, F13.1, F22 (Danas), §2 (Danas < 1 s), §7 (performance); TECH §5.6; DB §5.1; D101

## What to build
The home screen, filling T016's `Danas` placeholder.

**Snapshot:** `TodaySnapshot` is built from **one read transaction** using the DB §5.1 queries.

**`StateReconciler`** runs first. It applies date-driven transitions through the runner (T051) with `auto:…:{date}` keys:
- `training → deload` on the first planned deload day;
- `deload` / `taper → retesting`;
- macrocycle `active → review` after the last cycle;
- proposals whose basis changed → `expired`.

**UI:**
- one dominant 56dp action chosen by `resolveNextAction` (T024, D101 rules), routing to the right screen; screens that don't exist yet are T016 placeholders;
- cycle goal, phase and expected duration;
- today's change with its reason ("Danas 2 serije manje zbog umora");
- rest days show "Odmor" and the next training date;
- a banner slot above the action. Backup banners are wired in T069, elbow and day-change banners here.

## Context for the agent
- Never generate a plan from this screen.
- Measure the target from PRD §2: Danas in < 1 s after unlock. Use a fixture DB with about 52 weeks of data on the emulator and record the result.

## Acceptance criteria
- [ ] Compose tests: each of the 12 D101 rules shows the right action from a fixture DB state.
- [ ] The reconciler is idempotent: running twice on the same day gives one transition and one audit row.
- [ ] Banners never replace the main action.
- [ ] Measured: Danas renders in < 1 s on the emulator with the 52-week fixture (result in completion notes).
- [ ] The main action stays visible at `fontScale` 2.0.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T060-danas-screen
