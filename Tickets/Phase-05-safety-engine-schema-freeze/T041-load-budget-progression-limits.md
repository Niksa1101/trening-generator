# T041 — Load budget & progression limits

**Phase:** 05 — Safety engine & schema freeze
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009, T026
**Covers:** PRD F15.2, F7.4, F14.4, F8.5, F9; TECH §4.5 step 8 (budget); D11, D97

## What to build
`week/Budget.kt`.

**Daily and weekly budgets**, each counted separately:
- sets and reps per exercise and per family (pull / push / legs);
- weight and variant;
- isometric duration, kept separate and never converted into reps;
- work and rest time;
- intense sets;
- RIR;
- optional session RPE × minutes;
- a muscle budget estimate from the T026 muscle tags (direct and indirect hard sets).

**What counts:** active rest, complexes, HIIT, extra sets, penalty (when allowed), and rehab that loads the same structures (only if a dose was entered, F9).

**Limits:**
- In elbow mode, weekly growth is at most +15% per exercise. It is a cap, not a target (D11).
- Family and density are also limited by what was actually tolerated.
- Only one main dimension progresses per step (reps, sets, load/variant or density).
- No make-up after a missed week.
- Without a valid base, start conservatively, with no division by zero.

**Reason codes:** `budget_cap`, `weekly_growth_cap`, `progression_one_dimension`.

## Context for the agent
- Budget history isn't stored in the DB (D97); this is pure computation inside the pipeline.
- Maintenance doses (F14.4) are not added when they would exceed the budget.

## Acceptance criteria
- [ ] One test per rule: the +15% cap, one dimension per step, no make-up, conservative start without a base.
- [ ] Every substitution, accessory, HIIT and active-rest block is counted.
- [ ] Isometrics and added weight are never converted into reps (test).
- [ ] Deterministic; Kover ≥ 90%.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-18, branch ticket/T041-load-budget-progression-limits
