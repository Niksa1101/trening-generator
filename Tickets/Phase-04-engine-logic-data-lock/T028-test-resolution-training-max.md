# T028 — Test resolution & training max

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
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
- [x] AT07: 10 reps at RIR 2 → observed 10, estimated 12, TM 10, no PR flag.
- [x] AT08: dips forbidden → the P test is deferred and doesn't block the other tests.
- [x] Derived values are flagged; a deferred test doesn't block a safe plan; a beep level gets no RIR.
- [x] A test from the previous retest that is still compatible is reused, not re-requested.
- [x] Deterministic; Kover ≥ 90%.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T028-test-resolution-training-max

**Built (`android/engine/src/main/kotlin/dev/trening/engine/trainingmax/`):** `ResolveTests.kt` (`resolveTests`, `SUBMAX_TARGET_RIR`) replaces the T009 stub; `TestResolutionModels.kt` gains defaulted fields: `TestRecord.bandLabel`, `TestResolutionInput.forbiddenTests` / `intendedConditions`, `RequiredTest.targetRir` / `blocking` / `reusedFrom` / `derivedFrom`, `TrainingMaxProposal.isLevel` / `pr` / `derivedFrom` / `factorBp` / `conservativeFactorBp` / `protocol` / `bandLabel`, `TestResolution.missing` / `bandRetest` / `bezAZ` / `noDipsMax` / `ignored` / `canBuildPlan`. The legacy `bases/` functions are untouched (`DERIVATIONS`, `MINIMUMS`, `ELBOW_NOT_TESTED`, `RIR_CODES`, `BandRequirement` are reused).

**Extension points:** T083 (TM revisions during a cycle) starts from `TrainingMaxProposal` (observed / estimated / TM stay separate). `RequiredTest` list + `missing` feed `test_battery.required_codes_json` (T021 test week, T036 text for `tm_*`, `retest_submax`, `tm_deferred`, `injury_forbidden_family`). `modifications` (stage `training_max`) carry `args["test"]`.

**Decisions:** D152 (`resolveTests`: test list, reuse, initial TM, derived bases).

**Deviations:** none from the ticket. Interpretations (all in D152): burpee when `nextGoal ?: goal` is Izdržljivost; Izgled-only uses `kalibracija`; derived bases are computed from the conservative TM, not from observed; an elbow-mode old max gives a 0.8 fallback (Sistem 13.3) instead of blocking.

**Follow-ups:** T036 needs Serbian text for the reason codes above and for `RequiredTest` statuses; the caller (T068/T021) must pass only the immediately previous retest in `previous` and the new band/support/tempo as `intendedConditions` so incompatible results are re-requested.

**How to verify (from `android/`):** `./gradlew preCommit`; `./gradlew :engine:test --tests 'dev.trening.engine.trainingmax.*'` (`ResolveTestsTest`: AT07, AT08, elbow variant, banned tests, reuse and incompatibility, derived flags, beep level, conservative factor, band minimums, comparability, determinism, invalid input) and `EngineFacadeTest`.
