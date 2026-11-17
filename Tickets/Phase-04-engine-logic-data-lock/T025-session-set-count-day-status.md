# T025 — Session set count & day status

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009
**Covers:** PRD F5.2, F5.3; TECH §3.3 (`web/src/lib/plan/set-count.ts` → `:engine` `session/`); DB §5.3; D44

## What to build
`session/`, the port of `web/src/lib/plan/set-count.ts`:
- `itemSetCount` per block kind: each pyramid or ladder step, each TH/BH part and each EMOM round counts as a set;
- the day status: `completed` or `partial` from checked sets, `skipped` only with a reason;
- `cancelled_from_set` for safety stops: cancelled sets don't count as missing and don't turn the day into a failure.

## Context for the agent
- The Kotlin input is the session snapshot model (plan item + set logs). Keep it independent of Room; mapping is in `:data`.
- Port the tests from `web/tests/plan/`.

## Acceptance criteria
- [ ] The ported `web/tests/plan` tests pass.
- [ ] Tests for TH/BH parts, JR/ladder steps, EMOM rounds and penalty counters.
- [ ] Safety-cancelled sets are excluded from the "missing" count (test).
- [ ] `skipped` without a reason is rejected.
- [ ] Kover ≥ 90%.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T025-session-set-count-day-status
