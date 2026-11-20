# T049 — Specialization: incline/decline rebalance

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T026, T039, T041
**Covers:** PRD F20.1, F20.2, F20.4, F14.4; TECH §4.4 (`applySpecialization`), §4.5 step 6; AT15, AT16, AT18

## What to build
`specialization/` `applySpecialization`. It replaces T009's identity stub, keeping the same signature.

**Measure and protect:**
- Measure the weekly incline reps and separate sets after slot mapping.
- Candidates for reduction are auxiliary incline blocks only. Regular push-ups and blocks that serve the active max/beep goal, tests, rehab and maintenance are protected.

**Reduce incline:**
- In normal mode, cut auxiliary incline by about 30–50% (a `RuleConfig` preference, not a quota).
- In elbow mode, removal is allowed, but decline replaces it only when individually tolerated. Without a safe replacement, the user simply does less.

**Add decline:**
- 1–2 work sets per exposure, 8–15 reps at 2–4 RIR, rest 90–150 s.
- Primarily on Thursday; Saturday only when it doesn't hurt recovery; Monday if the Saturday density slot is overloaded.
- Decline is a separate block. It never replaces incline 1:1 inside pyramids, EMOM or complexes. When a complex member is removed, the whole complex is recomputed with no compensation.

**Hard limits:**
- Letnji's existing decline counts toward specialization and is not duplicated (AT15).
- An incline used as a P-phase substitution (`rehab_substitution = true`) is never turned into decline (AT16).
- Total push demand and elbow load don't grow because of specialization. Without budget, the accessory shrinks or is dropped, with a reason (AT18).

## Context for the agent
- Default profile: `chest_upper` + `delt_side` at high priority. The wizard fills it; the engine reads the targets.
- The lateral raise is T050 (same package, separate files).

## Acceptance criteria
- [x] AT15: Letnji's decline is counted and nothing is duplicated.
- [x] AT16: an incline that is a P0 substitution stays, with its protection.
- [x] AT18: no equipment or no budget → dropped with a reason; no invented load.
- [x] Property test: total push demand never rises compared to the input.
- [x] Deterministic; Kover ≥ 90%.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-20, branch ticket/T049-specialization-incline-decline
- The step-6 specialization function measures auxiliary incline work, preserves protected work, and uses the freed dose as the limit for separate decline blocks.
- Added optional recovery eligibility for a Saturday slot. Normal modes can use the Thursday slot and a Monday fallback. Elbow modes also require applicable safety caps and a tolerated height.
- Tests cover Letnji, a P0 rehabilitation substitution, missing equipment and budget, complex recalculation, and the property that total push demand cannot grow. The engine coverage gate passes.
- Decision D171 records the legacy-role and budget assumptions.
