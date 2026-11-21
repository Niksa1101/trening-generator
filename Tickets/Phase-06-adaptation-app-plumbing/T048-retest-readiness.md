# T048 — Retest readiness

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T038
**Covers:** PRD F18.2, F2.7, F17; TECH §4.4 (`evaluateRetestReadiness`); AT13 (engine)

## What to build
`readiness/` `evaluateRetestReadiness` (in its own model file from T009), replacing the stub.

The decision is `standard`, `submaximal`, `partial`, `defer` or `bridge`, plus the list of conditions that aren't met.

**Requirements:**
- a check-in and a review of the recent relevant sessions;
- stable systemic recovery;
- no acute illness and no safety signal;
- no significant worsening of local function or pain;
- the specific movement was tolerated.

**Rules:**
- In elbow mode, a max test of a forbidden movement stays forbidden, whatever the calendar says.
- If the criteria aren't met, propose continuing the deload and a re-check in the next available slots, or a professional assessment.
- A `bridge` without a new test is allowed with the existing conservative training maxes, when a safe dose exists.
- An unmeasured result is never estimated as a personal record.

## Acceptance criteria
- [ ] AT13 engine part: an unsafe retest → defer, partial or bridge, with the missing conditions listed; no mandatory max test.
- [ ] A partial retest leaves the unsafe items `deferred`.
- [ ] Forbidden max tests stay forbidden in elbow mode (test).
- [ ] Deterministic; Kover ≥ 90%.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T048-retest-readiness
