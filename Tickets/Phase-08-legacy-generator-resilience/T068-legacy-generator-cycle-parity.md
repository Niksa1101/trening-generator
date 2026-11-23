# T068 — Legacy generator & cycle parity

**Phase:** 08 — Legacy generator & resilience
**Status:** in-progress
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
- [ ] Every parity cycle and recompute case is identical, except documented exceptions (with reason and D reference).
- [ ] `inputsHash` equals TS for every case.
- [ ] Recompute: no output before `fromDate`; the template index continues (tests).
- [ ] Deterministic (two runs give an identical output and hash).
- [ ] All 13 `cycleCalendar` vectors from `units.json` (`calendar`) pass through `buildCalendar`, and the filter that skips them in `CalendarTest` is removed (T010 left them here; review T091, D124).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-23, branch ticket/T068-legacy-generator-cycle-parity

_(filled in by the agent when done)_
