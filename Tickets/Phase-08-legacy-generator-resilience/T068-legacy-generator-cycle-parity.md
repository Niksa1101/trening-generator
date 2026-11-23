# T068 — Legacy generator & cycle parity

**Phase:** 08 — Legacy generator & resilience
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T005, T012, T013, T014, T021, T046, T058
**Covers:** PRD F3.1–F3.8, §2 (accuracy); TECH §4.2 (`generate.ts`), §4.3, §4.5 (`recomputeFrom`), §10.3; D72, D85; AT24

## What to build
`legacy/LegacyGenerator.kt` provides `generateCycle`, `recomputeFrom` and `buildCalendar`, replacing T009's stubs. It reuses the shared pieces T021 wrote.

`LegacyParityTest` runs every `parity/cycle-*.json` and `parity/recompute-*.json` case:
- it deserializes the input, runs the Kotlin engine and compares JSON trees with the T005 harness (`engineVersion` ignored);
- `inputsHash` must be identical;
- a difference fails the test unless it's in `parity-exceptions.json` with a decision reference.

## Context for the agent
- Every difference from TS is a port bug, except documented exceptions (TECH §4.3).
- `recomputeFrom` returns output only for days `>= fromDate`, and the template week index continues.

## Acceptance criteria
- [x] Every parity cycle and recompute case is identical, except documented exceptions (with reason and D reference).
- [x] `inputsHash` equals TS for every case.
- [x] Recompute: no output before `fromDate`; the template index continues (tests).
- [x] Deterministic (two runs give an identical output and hash).
- [x] All 13 `cycleCalendar` vectors from `units.json` (`calendar`) pass through `buildCalendar`, and the filter that skips them in `CalendarTest` is removed (T010 left them here; review T091, D124).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-23, branch ticket/T068-legacy-generator-cycle-parity

**Built (`:engine`, `dev.trening.engine.legacy`)**
- `LegacyGenerator.kt`: `generateCycle(input, policyFactory = defaultElbowPolicyFactory)`, `recomputeFrom(input, fromDate: LocalDate, history, policyFactory)` and `cycleCalendar(goal, startDate, elbowMode, template?)` (+ `CycleCalendarWeek`), replacing the T009 stubs. A step-by-step port of `generate.ts`: `buildCalendar` (T021), `mapWeek`, `ElbowPolicy` (T058: `phasesFor` -> `scheduleOptions` -> `transformDay` -> `minEmomIntervalSec` -> `expandDay`), `expandBlock` / `expandAbsHiit` (T046), fixed items, retest via `testWeekDays` (T021). `Engine.generateCycle/recomputeFrom` already delegate (no facade change).
- Tests: `LegacyParityTest` (151 cases: every `parity/cycle-*.json` and `recompute-*.json`; JSON tree compare with `engineVersion` ignored, `inputsHash` equal, errors by `code`; fails on invalid or stale entries in `parity-exceptions.json`), `LegacyGeneratorTest` (determinism, recompute cut-off and template-index continuation, hash dependence on kind/fromDate/history, history changes elbow phases, input errors, `nextGoal`, the 13 `cycleCalendar` vectors), `CalendarTest` (the filter that skipped `cycleCalendar` is gone; the vectors run through `buildCalendar`).

**Extension points:** `generateCycle`/`recomputeFrom` take an optional `ElbowPolicyFactory` (TS `GenerateOptions`); the app and T074 call them through `Engine`. `cycleCalendar` is for wizard preview and `cycle.end_date`.

**Decisions:** D196 (engine: legacy generator, hash envelope, `cycleCalendar`, harness removal).

**Deviations**
- No parity exceptions were needed: all cycle and recompute cases are identical to TS 1.1.0 (no `parity-exceptions.json`).
- `ElbowDayHarness` (T058, test-only) is now a thin wrapper over `generateCycle`; `ElbowCycleParityTest` was removed because `LegacyParityTest` covers the same 87 elbow cycles plus the rest.
- Retest still uses `expandTestWeekBlocks` from T021 (same output, `TestWeekParityTest` and `LegacyParityTest` verify it) instead of the T020 dispatcher.
- Code matched the blockers' completion notes.

**Follow-ups:** none.

**How to verify (from `android/`):** `./gradlew preCommit`; `./gradlew :engine:test --tests 'dev.trening.engine.legacy.*' --tests 'dev.trening.engine.calendar.CalendarTest'`.
