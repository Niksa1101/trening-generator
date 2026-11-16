# T015 — Legacy schedule mapping

**Phase:** 03 — Contracts, catalog & shells
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T004
**Covers:** PRD F3.4, D10; Sistem 13.7; TECH §4.2 (`schedule.ts`); D30, D69

## What to build
`schedule/Schedule.kt`, ported from `web/src/lib/engine/schedule.ts`. It maps template days onto the user's 7-day schedule:
- `mapWeek` with each template's slot priority list;
- the last upper slot alternates between days by week parity; an omitted day is never moved;
- leg days map in order; extra slots become rest;
- the pre-heavy slot (the upper day before slot 1) caps pulls at 75%: AZ × MAX and ladders → 2 × 70% AZ, myo → flat 70 / 60 / 50;
- `deHeavy*`: the heaviest grip work (AZ, top sets ≥ 80%, MAX, myo, penalty) stays on slot 1 only; elsewhere it is lowered on the same day (myo → flat sets, penalty → flat 70% Zs) or left out;
- in elbow mode L0–L2, slot 3 is EMOM only;
- `validateSchedule`: 2–4 upper days and 1–2 leg days; in elbow mode no two upper days in a row, including Sunday → Monday.

## Context for the agent
- `schedule.ts` imports only types from `blocks` (`BlockModifiers`, `PctQuery`). Those are in `model/` since T004, so this ticket doesn't wait for the block port.
- Error codes from `validateSchedule` must equal the TS codes.
- Day roles and SLOT provenance records (v2) are T029, not here.

## Acceptance criteria
- [ ] Every vector in `parity/schedule.json` passes, including invalid schedules with their error codes.
- [ ] The ported `schedule.test.ts` passes.
- [ ] Kover ≥ 90% for `schedule/`.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T015-legacy-schedule-mapping

_(filled in by the agent when done)_
