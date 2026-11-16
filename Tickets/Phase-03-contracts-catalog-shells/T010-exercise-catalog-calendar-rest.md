# T010 — Exercise catalog, calendar & rest

**Phase:** 03 — Contracts, catalog & shells
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T004
**Covers:** TECH §4.2 (`exercises.ts`, `calendar.ts`, `rest.ts`); Sistem 5; D95

## What to build
The port of three TS files, each checked against T002's fixtures:
- `catalog/Exercises.kt`: exercise catalog, movement patterns and families, `getExercise`;
- `calendar/Calendar.kt`, over `LocalDate`: day of week, `addDays`, `diffDays`, `toDayNumber`; weeks start on Monday;
- `rest/Rest.kt`: rest per block type (Sistem 5).

## Context for the agent
- Port 1:1 from `web/src/lib/engine/{exercises,calendar,rest}.ts`; port the matching tests from `web/tests/engine/`.
- v2 catalog fields (muscle tags, equipment, tissue) come in T026. Keep the `Exercise` type easy to extend: new fields will have defaults.
- Calendar uses `toEpochDay`; no `LocalDate.now()` (engine purity).

## Acceptance criteria
- [ ] The serialized catalog equals `parity/catalog.json`.
- [ ] Every `defaultRest` vector in `parity/units.json` passes.
- [ ] Calendar tests: Monday is the week start, `diffDays` and `addDays` across month and year boundaries, `toDayNumber` matches TS.
- [ ] The ported TS tests (`exercises.test.ts`, `calendar.test.ts`, `rest.test.ts`) pass.
- [ ] Kover ≥ 90% for these packages.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T010-exercise-catalog-calendar-rest

_(filled in by the agent when done)_
