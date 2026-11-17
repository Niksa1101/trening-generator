# T021 — Legacy test week generation

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T010, T011, T015
**Covers:** PRD F2.1, F2.6, F3.3 (burpee test); Sistem 2.2–2.4, 13.3; TECH §4.2 (`templates/test-week.ts`, `generateTestWeek` in `generate.ts`)

## What to build
The test week template and `generateTestWeek` in `legacy/`, replacing T009's stub in its package file:
- the full test week per Sistem 2.2: tests on days 1–6, day 7 rest;
- the elbow variant: pulls tested submaximally with RIR; no AZ, Zs, Ns, P, Ps, beep Z or beep P; tests only on allowed upper slots; never two pull days in a row.

## Context for the agent
- This is the legacy output: reproduce TS 1.1.0 exactly, even where PRD v2 says something else (e.g. D12). The v2 observed/estimated/TM rules are T028.
- Write shared pieces of `generate.ts` (calendar building, etc.) as reusable functions in `legacy/`; T068 builds on them. List them in completion notes.
- Fill the test-week placeholder from T004; don't edit the registry.

## Acceptance criteria
- [x] Every `parity/testweek-*.json` case gives an identical output and `inputsHash` (harness from T005).
- [x] The elbow variant excludes the listed tests and never schedules pulls on consecutive days (tests).
- [x] The ported `test-week.test.ts` passes.
- [x] `weeks` / `days` of the test-week source are a `val` or `by lazy`, never a getter that rebuilds the template on every call (review T090).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T021-legacy-test-week-generation

**Built (`android/engine/src/main/kotlin/dev/trening/engine/`):**
- `templates/TestWeekTemplate.kt` (zamenio placeholder iz T004, registar nedirnut): `TEST_DEFS`/`TestDef`, `ELBOW_EXCLUDED_TESTS`, `testInstructions(code, rir)` i objekat `TestWeekTemplate` (`days(TestWeekOptions)`): normalna nedelja (Sistem 2.2/9.5, burpi na dan 3 samo za izdrzljivost, retest po `nextGoal`) i lakat raspodela (vuca Z/A/N sa 2 u rezervi po upper slotovima, S na slot 1, B(+BUR) na slot 2, beep S na poslednji; vuca nikad zaredom, inace `invalid_schedule`). Cetiri normalne nedelje su `by lazy` (ne getter koji gradi pri svakom pozivu).
- `legacy/TestWeekGenerator.kt`: `generateTestWeek` (zamenio stub) i `internal testWeekDays(TestWeekDaysOptions)` / `TestWeekDays`.
- `legacy/TestWeekBlocks.kt`: `internal expandTestWeekBlock(s)` (grane `test` i `tekst` TS `expandBlock`).
- `legacy/LegacyCalendar.kt`: `buildCalendar`, `CalendarWeek`, `ELBOW_DELOAD_EVERY`.

**Reusable za T068:** `testWeekDays` (isti kod za retest: `kind = RETEST`, `goal` = sledeci cilj, `maxes` = efektivni maxevi tekuceg ciklusa, `phasesFor`), `buildCalendar`, `Templates.getTestWeek`, `Canonical.legacyInputsHash`. `cycleCalendar` i 13 vektora iz `units.json` ostaju za T068 (D124).

**Decisions:** D142 (engine: test nedelja: blokovi u `legacy/`, `engineVersion`, kes, `buildCalendar`).

**Deviations:** ticket ne navodi da `generateTestWeek` treba `expandBlocks` iz T020 (nije blokator): napisane su samo grane `test` i `tekst` (D142). `TestWeekPlan.engineVersion` je `ENGINE_VERSION` 2.0.0, ne 1.1.0 (paritet ga ignorise; `inputsHash` ima legacy ovojnicu). Izmenjeni su i tudji testovi koji su pretpostavljali stub: red `generateTestWeek` u `EngineFacadeTest` i test placeholdera u `TemplatesRegistryTest`.

**Follow-ups:** T068 pri povezivanju generatora moze da zameni `expandTestWeekBlocks` dispecerom iz T020 (isti izlaz; `TestWeekParityTest` to proverava).

**How to verify (from `android/`):** `./gradlew preCommit`; `./gradlew :engine:test --tests 'dev.trening.engine.legacy.*' --tests 'dev.trening.engine.templates.TestWeekTemplateTest'`. `TestWeekParityTest` (20 `parity/testweek-*.json`: izlaz, `inputsHash`, greske), `TestWeekTemplateTest` (33 `getTestWeek` vektora, `TEST_DEFS`, 30 `testInstructions` + port `test-week.test.ts`), `TestWeekGeneratorTest` (svih 3^7 rasporeda u lakat rezimu: iskljuceni testovi, upper-only, vuca nikad zaredom), `LegacyCalendarTest`.
