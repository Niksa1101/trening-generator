# T065 — Istorija (history)

**Phase:** 07 — Elbow policy & daily screens
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T052
**Covers:** PRD F10, F19.1 (comparability)

## What to build
A history screen, reachable from Napredak or Plan (route chosen and noted).

**The list** shows finished cycles and macrocycles, with:
- goal, template and dates, and whether elbow mode was on;
- results before and after (difference and %), only for comparable protocols;
- % of sets done (baseline / adjusted / actual);
- priorities;
- development weeks per goal.

**Opening an old cycle** shows it **read-only**, reusing the T052 plan screens.

## Acceptance criteria
- [ ] Only comparable protocols are compared; a protocol change is shown as a new reference.
- [ ] A read-only cycle has no editing actions (test).
- [ ] Fixture-based tests for the list numbers.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-22, branch ticket/T065-history

_(filled in by the agent when done)_
