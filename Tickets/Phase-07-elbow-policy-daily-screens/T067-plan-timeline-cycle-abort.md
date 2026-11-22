# T067 — Plan timeline (macrocycle) & cycle abort

**Phase:** 07 — Elbow policy & daily screens
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T027, T051, T052
**Covers:** PRD F4.3, F14.2, F22 (Plan); DB §5.9 (`aborted`, `discarded`); TECH §5.5 (`Plan`)

## What to build
The Plan tab root becomes a macrocycle timeline:
- actual and provisional dates for test, development, elbow deload, deload / taper, retest and bridge;
- the planned goal shown separately from the locked one;
- the current position, so the user never has to work out which week it is;
- tapping a cycle opens T052's cycle screen.

**Actions:**
- **Abort the current cycle:** one confirmation, a transition through the runner, and an audit entry.
- **Discard a provisional cycle:** through a macrocycle revision.

## Acceptance criteria
- [ ] Provisional cycles are clearly labelled as provisional (text, not only colour).
- [ ] Abort needs exactly one confirmation and records the transition (test).
- [ ] The timeline updates when dates move (fixture with a deferred retest).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-22, branch ticket/T067-plan-timeline
