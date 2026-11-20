# T010 — Exercise catalog, calendar & rest

**Phase:** 03 — Contracts, catalog & shells
**Status:** done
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
- [x] The serialized catalog equals `parity/catalog.json`.
- [x] Every `defaultRest` vector in `parity/units.json` passes.
- [x] Calendar tests: Monday is the week start, `diffDays` and `addDays` across month and year boundaries, `toDayNumber` matches TS.
- [x] The ported TS tests (`exercises.test.ts`, `calendar.test.ts`, `rest.test.ts`) pass.
- [x] Kover ≥ 90% for these packages.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T010-exercise-catalog-calendar-rest

**Built (all in `android/engine/src/main/kotlin/dev/trening/engine/`):**
- `catalog/Exercises.kt`: `Exercise` (`@Serializable`, same field names as TS `ExerciseDef`), `EXERCISES` (ordered `Map<ExerciseCode, Exercise>`; init fails if a code has no definition), `getExercise`, `isExerciseCode(String)`, `isDipsFamily`, `exercisesByFamily`, `exercisesByPattern`.
- `calendar/Calendar.kt`: `parseIsoDate`, `formatIsoDate`, `toDayNumber`, `dateOfDayNumber`, `fromDayNumber`, `addDays`, `diffDays`, `weekdayIndex`, `weekdayOf`; each has a `LocalDate` and an ISO-string overload (model fields such as `startDate` are `String`). Weeks start on Monday; the day number is an `Int` (`toEpochDay`).
- `rest/Rest.kt`: the whole of `rest.ts`: `RestValue`, `RestQuery`, `defaultRest`, `resolveRest`, `roundRestSec`, `scaleSec`, `applyRestFactor`, `formatRest` (the factor functions are what the elbow modifiers T022/T058 import).

**Extension points:** T026 adds v2 fields to `Exercise` with defaults; the `ExercisesTest` parity check against `catalog.json` then needs either a v2 export or an entry in `parity-exceptions.json` (with a D reference). T011/T015/T020/T022 import `getExercise`, `defaultRest`/`resolveRest` and the calendar functions as they are; `cycleCalendar` (T068, `buildCalendar`) should use the `LocalDate` overloads.

**Decisions:** D124 (engine: katalog vezbi, kalendar i pauze).

**Deviations:** none from the ticket. T004's code matched its completion notes (`RestSpec`, `RestKind`, `ScheduleDay`, `EngineException`, `normalize`). The 13 `cycleCalendar` vectors in `units.json` -> `calendar` are left to T068 (they belong to `buildCalendar`; T068 has the criterion, the filter in `CalendarTest` goes away there).

**Follow-ups:** none blocking. `RestQuery` is `@Serializable` only so the parity test can decode the vector inputs.

**How to verify (from `android/`):** `./gradlew preCommit` (green; line coverage of the three packages is about 99%, whole `:engine` above the 90% bound). Test classes: `ExercisesTest` (8 tests: `catalog.json` exercises/order/byFamily/byPattern/dipsFamily/isExerciseCode + port of `exercises.test.ts`), `CalendarTest` (66: 57 `units.json` vectors incl. errors, port of `calendar.test.ts`, Monday week start, month/year boundaries, every day 1600-2400 against an independent days-from-civil), `RestTest` (4339: all 4280 `defaultRest` vectors + `resolveRest`, `applyRestFactor`, `roundRestSec`, `scaleSec`, `formatRest` vectors + port of `rest.test.ts`).
