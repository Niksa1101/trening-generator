# T095 — Review fixes for phase 9 (T073–T076)

**Phase:** 09 — Week builder & onboarding
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T073, T074, T075, T076
**Covers:** phase 9 review; TECH §4.5 (step 9), §4.6; PRD F16.3, F18.1, F17; D203, D208, D209

## What to build

### A. Final validator enforces each day's projected elbow caps (buildWeek)

D203 says the final validator applies the strictest absolute caps for each day's projected phase. The code does not do this:
- `ElbowModifierEnv.validationLimits()` in `week/BuildWeek.kt` is never called.
- `BaselineWeek.elbowEnvironments` and `LegacyWeekSlice.elbowEnvironments` are filled but never read.
- The per-day overload `validatePlan(draft, config, capReference, constraintsForDay)` has no caller.

As a result, in elbow mode without `input.safety`, the final validator (step 9) checks no L/P caps after specialization, recovery and budget.

Fix: in `buildWeek`, use the per-day overload only in final validation. For each day, combine the existing safety constraints with `environment.validationLimits()` via `combinedSafety`. The legacy elbow policy already applies the caps during template generation. Keep the golden output unchanged with no overlays (AT24) and record any dose changes with overlays in DECISIONS.

### B. Pain rise is compared within the same region (post-workout tolerance)

`SessionTolerances.evidence` sets `painAfter` and `painBefore` as maxima across **all** regions. The rise check (`after - before >= POOR_PAIN_RISE`) compares different regions. Example: before training, shoulder 4 and elbow 0; after training, shoulder 3 and elbow 3. The elbow rose by 3, yet the computed rise is −1, so no poor signal. This breaks D208 ("porast od >= 2 u odnosu na check-in pre treninga") and the KDoc ("po regiji").

Fix: compute the rise per region, and also per location for the elbow. Pass the largest rise, or a precomputed `painRise`, to `PostWorkoutFacts`. Update the `PostWorkoutFacts` documentation.

### C. Re-validate the repeated tolerated week (reactive deload)

`PlanBuilder.resumeDays` in `recovery/ReactiveRecovery.kt` copies the last tolerated week one or two weeks later. It keeps that week's old `elbowPhase` and `dipsPhase` and never runs `validatePlan`. After a regression or a stricter phase decision, the repeat can carry a dose above the current caps. Unlike the deload week, the repeat bypasses the anchor's `safety`.

Fix: run the resumed days through `validatePlan` with the anchor's `safety`. Assign the phases the anchor week would have on those dates, or the stricter of the old and current phases. Days left with no work become rest days, as in `deloadDays`.

### D. [nit] Request notification permission before the wizard closes

`WizardBackupStep.finish` launches `RequestPermission` and calls `onFinish` in the same tap, so the wizard closes while the system dialog is open. Request the permission first and continue from the result callback, whatever the answer. Denying the permission still only turns off OS notifications.

### E. [nit] Saving post-workout data survives closing the screen

`PostWorkoutViewModel.save` runs in a cancellable `viewModelScope`. If the user taps "Sačuvaj" and leaves at once, the Room transaction is rolled back, or the trend evaluation is skipped. Run write + evaluate under `NonCancellable`, the same way `WizardViewModel.persist` does.

## Context for the agent

- Implement on `ticket/T095-review-fixes-phase-9`.
- A and C are engine-only (`:engine`, no Android). B lives in `:data` (`SessionTolerances`) and engine `readiness/PostWorkoutTolerance.kt`.
- Do not change the Room schema.

## Acceptance criteria

- [x] A: an elbow-mode `buildWeek` test with no `input.safety`, with specialization and/or a recovery phase, leaves no item above the projected L/P cap for its day. `validationLimits` is used. No dead `elbowEnvironments` remain. AT24 golden parity still passes.
- [x] B: the shoulder 4→3, elbow 0→3 case gives `toleratedWell = false`. The single-region rise and no-check-in cases keep their current behavior.
- [x] C: when the tolerated week was in a looser phase than the anchor, the repeated week passes `validatePlan` under the anchor's constraints. Existing `ReactiveRecoveryTest` and `ReactiveDeloadTest` stay green.
- [x] D: in a Robolectric test, the wizard finishes only after the permission result, whether granted or denied.
- [x] E: cancelling the ViewModel scope right after `save()` still leaves the saved values in the database (test).
- [x] `./gradlew preCommit` passes; Kover stays ≥ 90% overall and per package.
- [x] Definition of done (README §4).

## Completion notes

Claimed 2026-11-24, branch ticket/T095-review-fixes-phase-9

- `:engine` applies each day's projected L/P caps in `buildWeek` and validates the repeated week with the stricter L/P phases after reactive deload. Validator changes follow the deload changes in sequence. See D211.
- `:engine` and `:data` measure pain rise between matching region and location pairs, using the worst entry across sides. The Room schema is unchanged.
- `:app` waits for the notification permission callback before finishing setup, and the post-workout write and trend evaluation survive closing the screen. The ViewModel test verifies the saved RPE in Room after clearing the store.
- Verification from `android/`: `BuildWeekTest`, `LegacyGoldenTest`, `PostWorkoutToleranceTest`, `ReactiveRecoveryTest`, `ReactiveDeloadTest`, `PostWorkoutRepositoryTest`, `WizardScreenTest`, and `PostWorkoutViewModelTest`. `./gradlew preCommit :engine:koverXmlReport --max-workers=2` passed. Kover measured 99.05% overall and 93.75% in the lowest-covered package. No instrumented tests are needed for this ticket.
