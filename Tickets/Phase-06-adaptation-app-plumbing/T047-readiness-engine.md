# T047 — Readiness engine

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T039
**Covers:** PRD F16.1–F16.3, F8.5, F22.1; TECH §4.4 (`evaluateReadiness`), §4.5 step 8; D78; AT09, AT10

## What to build
`readiness/` `evaluateReadiness`, replacing T009's stub.

**Status: green / yellow / red / missing.** Inputs: check-in, local pain, active phases, history and `RuleConfig`.
- Yellow signals: sleep < 6 h, energy ≤ 2/5, fatigue ≥ 4/5, stress ≥ 4/5, or a relevant mild performance drop.
- One yellow signal without worsening → keep the dose.
- Several signals, or a confirmed drop → reduce planned volume by 15–25% (`floor`), with no failure sets and no density increase.
- Red (marked unusual fatigue, acute illness, significant loss of function or a safety signal) → no intense training or test.

**Personal baseline:** built over the first 7–14 days, with conservative defaults until then. Morning heart rate is used only once there are enough reliable measurements.

**Local pain** is an independent control. Good sleep or energy can't compensate for it.

**Missing check-in** → no load increase. In active injury mode, a safety check is required before provoking work.

**Allowed daily adjustments:**
- remove optional or accessory sets;
- reduce target sets or reps;
- extend rest;
- drop HIIT;
- substitute an approved easier exercise.

The output day has already passed `validatePlan` (T039), and each change carries reason codes.

**Trend detection** produces proposal flags (reactive deload, TM revision) that need confirmation. Triggers:
- at least 2 of the last 3 comparable sessions poorly tolerated;
- several consecutive days of heavy fatigue;
- a ≥ 10% performance drop under the same conditions.

Comparable means the same template day, band, height and tempo, and not an intentionally reduced session.

## Context for the agent
- There is no averaged score that hides a warning (F16.2). One good day never raises the load.
- D97 notes that "comparable sessions" have no stored key. Define the comparability rule here in the engine and record it as a decision.

## Acceptance criteria
- [x] AT09: one bad night with everything else good → no change to the whole cycle; at most a small daily correction or a check.
- [x] AT10: 2 of 3 comparable sessions poorly tolerated → a reactive deload proposal with its reason.
- [x] Good energy never cancels pain; the output never increases the load; a missing check-in → `missing` with no increase.
- [x] Comparable-session rule tests (different template day, band, tempo or an intentionally reduced session are excluded).
- [x] Deterministic; Kover ≥ 90%.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-20, branch ticket/T047-readiness-engine
Built `evaluateReadiness` in `:engine` package `readiness/`:
- `EvaluateReadiness.kt`: status (red > missing > yellow > green), local pain per region as independent control (restrictions + no TEST block), missing check-in / `requiresSafetyCheck` in active injury, trend proposals (`proposeReactiveDeload`, `proposeTrainingMaxRevision`), result always passed through `validatePlan` (T039).
- `ReadinessEvidence.kt`: check-in validation, yellow signals, resting HR (only with enough reliable baseline readings), comparable-session rule, consecutive-fatigue detection, worsening pain.
- `ReduceReadinessDay.kt`: 20% (midpoint of 15-25%, `floor`) reduction of sets/reps, removes HIIT/TEST/PENALTY/MYO, accessory/optional and to-failure blocks, keeps groups/round offsets/rest and never raises density.
- `ReadinessModels.kt`: new optional fields (`SessionComparisonKey`, `MovementConditions`, `recentCheckIns`, `activeInjuryRegions`, `unusualFatigue`, `functionLoss`, `worseRir`, outcome `proposeTrainingMaxRevision`, `requiresSafetyCheck`).
- `ValidatePlan.kt`: internal `validatePlan` overload with a reference plan for relative caps (strictest factor, no multiplication, unless RuleConfig allows combining).

Decision: D173 (comparability rule, status priority, reduction, trend). Deviations: "extend rest" and "substitute easier exercise" daily adjustments are not generated (reduce/remove/drop HIIT only); the rest is never shortened. Follow-up: T074 (`buildWeek`) / app tickets supply `SessionComparisonKey` for each planned day and session. Stub line for `evaluateReadiness` removed from `EngineFacadeTest`.
Verify: `./gradlew :engine:test :engine:koverVerify` (`readiness/ReadinessTest`, `EngineFacadeTest`), then `./gradlew preCommit`.
