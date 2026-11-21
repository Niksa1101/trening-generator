# T054 — Training execution screen

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T018, T025, T034, T036, T043
**Covers:** PRD F5.1–F5.3, F8 (display), F9, F22 (Trening), F22.1, F22.2; DB §5.2 step 4, §5.3; TECH §5.5 (`Trening`); AT23 (duplicate tap)

## What to build
`Trening(dayDate)`, filling T016's placeholder.

**What's shown:** items in order, each with target, target RIR, band label and a short instruction.

**Logging sets:**
- One tap on a set square checks the set. It defaults to the target and the actual number can be edited.
- TH/BH parts, JR and ladder steps and EMOM rounds are checked one by one; penalty sets are counted with the stepper.
- Each tap is an idempotent set upsert (DB §5.3).
- The first checked set moves the session to `in_progress`. If there's no session yet, one is created with a snapshot of the current plan day and `readiness_status = missing`; T071 later adds the check-in path.
- Use `TreningDependencies.recordSet`. While displaying the current plan, call `recordFromPlan` with the displayed item's plan ID, cycle ID and date. It creates the session and snapshot along with the first set in one transaction. A duplicate tap with the same plan item ID resolves to the same snapshot item. After loading the snapshot, use `record` with the session and snapshot item IDs. The timer uses the same `RecordSet` operation with snapshot IDs.

**Status and skipping:**
- Day status updates automatically (T025).
- Skipping a set, an item or the whole day requires a reason: time, equipment, fatigue, pain, safety or other.

**Other content:**
- Rehab/prehab text items can be checked, with an optional dose in `rehab_log` (F9).
- ABS/HIIT blocks are shown.
- "ne mogu / preskoči / prijavi bol" options; the safety stop button routes to `PrijaviProblem`, a placeholder until T079.

**Process death:** state comes back from the database.

## Context for the agent
- Training controls ≥ 56dp (F22.2). Accessory fields (kg, cm, variant) come in T085.
- Timers are T062; leave a hook where a set check will start the rest timer.

## Acceptance criteria
- [ ] One tap checks a set (Compose test); a double tap creates exactly one row.
- [ ] After process recreation the screen shows the same state.
- [ ] Skipping without a reason isn't possible; completed and partial status follow the checked sets automatically.
- [ ] Rehab text items and ABS/HIIT render; the rehab dose is optional.
- [ ] Controls are ≥ 56dp and work at `fontScale` 2.0; set squares are announced by TalkBack.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T054-training-execution-screen

_(filled in by the agent when done)_
