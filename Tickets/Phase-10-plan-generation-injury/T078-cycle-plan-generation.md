# T078 — Cycle plan generation (baseline)

**Phase:** 10 — Plan generation & injury flows
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T028, T051, T059, T074
**Covers:** PRD F3.1–F3.8, F14.2, F18.1, F21.2, §7 (generation < 2 s); DB §3.5, §5.4 (baseline), §5.7; D105

## What to build
`GenerateCyclePlanUseCase` turns a locked test battery into the cycle's baseline plan:
1. TM revisions (`resolveTests` / TM initialization, T028), confirmed as `initial`.
2. `buildWeek` (T074) for every week: development, transition (deload / taper per F18 baseline), retest, and elbow deload weeks.
3. In **one transaction**, write the baseline `plan_version` (`kind = baseline`, raw `inputs_json`, hashes, `rule_config`) with its weeks, days, blocks, items and provenance; `plan_version_training_max`; `recovery_phase` rows (overlaps merged per DB §5.7); the cycle's `current_plan_version_id` and planned dates; and the macrocycle's updated provisional dates.

Generation runs off the main thread (`Dispatchers.Default`).

## Context for the agent
- Display never regenerates; this is the only place a baseline is created (later changes are revisions, T059).
- Locking the battery and the `testing → training` transition are T082, which calls this use case.

## Acceptance criteria
- [x] The stored plan equals the engine output (mapper round-trip test on a full cycle).
- [x] Running it again with the same input gives the same hashes and is idempotent.
- [x] Overlapping recovery phases are stored merged; the DB §5.7 overlap guard returns 0.
- [x] Measured: generation < 2 s on the emulator (result in completion notes).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-24, branch ticket/T078-cycle-plan-generation

- `GenerateCyclePlanUseCase` accepts only a locked initial battery and runs the engine on `Dispatchers.Default`. T082 can call it after locking inside its outer transaction, then transition the cycle.
- `CyclePlanRepository` stores the complete baseline, confirmed initial TM revisions and their provenance, dates, merged recovery phases, and audit rows in one transaction. Before the first write it rechecks the source snapshot, including elbow activation. Idempotent retries return the stored version.
- The full-cycle mapper test compares weeks, days, blocks, items, provenance, and the TM links to engine output. Regression coverage includes reapplying the same input, battery dates, injury activation while generating, and a merged final deload with a stricter temporary elbow limit. Decision D213-plan-baseline.
- Verification commands from `android/`: `./gradlew preCommit`, `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.trening.app.domain.plan.CyclePlanPerformanceInstrumentedTest`. Pixel 9 Pro XL (API 37) measured 1,164 ms for Beast and 1,162 ms for winter elbow mode.
