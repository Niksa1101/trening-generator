# T028 — Test resolution & training max

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009, T010, T011
**Covers:** PRD F2.4–F2.7, F19.1, F19.2, F17 (elbow test), §4 D12; TECH §4.4 (`resolveTests`), §4.5 step 2; DB §3.4; AT07, AT08

## What to build
`trainingmax/`. **`resolveTests`** replaces T009's stub:
- lists the tests needed for the active and the next planned goal;
- reuses valid previous values: a valid result from the immediately previous retest is not repeated;
- uses safe derived values from Sistem 3;
- applies the elbow variant: submaximal pulls with RIR, a deferred P test, banned tests;
- marks results `deferred` where needed;
- checks comparability: same movement, grip, technique, tempo, band, support height and protocol.

**Training max initialization:**
- `observed`, and `estimated = observed + RIR` (never a PR);
- in injury mode, TM = `observed`;
- without injury, a reliable max test sets the TM, with an optional conservative factor from `RuleConfig`;
- a beep result stays a level (no RIR added);
- outputs `TrainingMaxRevision` proposals with `tm_*` reason codes.

## Context for the agent
- PRD D12 replaces the Sistem "+2" rule.
- The burpee test is added only when the next planned cycle is Izdržljivost (F3.3).
- TM revisions during a cycle (trend-based, +5% / +1 cap) are T083. This ticket covers initial values and retest values.

## Acceptance criteria
- [ ] AT07: 10 reps at RIR 2 → observed 10, estimated 12, TM 10, no PR flag.
- [ ] AT08: dips forbidden → the P test is deferred and doesn't block the other tests.
- [ ] Derived values are flagged; a deferred test doesn't block a safe plan; a beep level gets no RIR.
- [ ] A test from the previous retest that is still compatible is reused, not re-requested.
- [ ] Deterministic; Kover ≥ 90%.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T028-test-resolution-training-max

_(filled in by the agent when done)_
