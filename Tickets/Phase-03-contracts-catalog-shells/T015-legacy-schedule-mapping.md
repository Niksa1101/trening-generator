# T015 — Legacy schedule mapping

**Phase:** 03 — Contracts, catalog & shells
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T004
**Covers:** PRD F3.4, D10; Sistem 13.7; TECH §4.2 (`schedule.ts`); D30, D69

## What to build
`schedule/Schedule.kt`, ported from `web/src/lib/engine/schedule.ts`. It maps template days onto the user's 7-day schedule:
- `mapWeek` with each template's slot priority list;
- the last upper slot alternates between days by week parity; an omitted day is never moved;
- leg days map in order; extra slots become rest;
- the pre-heavy slot (the upper day before slot 1) caps pulls at 75%: AZ × MAX and ladders → 2 × 70% AZ, myo → flat 70 / 60 / 50;
- `deHeavy*`: the heaviest grip work (AZ, top sets ≥ 80%, MAX, myo, penalty) stays on slot 1 only; elsewhere it is lowered on the same day (myo → flat sets, penalty → flat 70% Zs) or left out;
- in elbow mode L0–L2, slot 3 is EMOM only;
- `validateSchedule`: 2–4 upper days and 1–2 leg days; in elbow mode no two upper days in a row, including Sunday → Monday.

## Context for the agent
- `schedule.ts` imports only types from `blocks` (`BlockModifiers`, `PctQuery`). Those are in `model/` since T004, so this ticket doesn't wait for the block port.
- Error codes from `validateSchedule` must equal the TS codes.
- Day roles and SLOT provenance records (v2) are T029, not here.

## Acceptance criteria
- [x] Every vector in `parity/schedule.json` passes, including invalid schedules with their error codes.
- [x] The ported `schedule.test.ts` passes.
- [x] Kover ≥ 90% for `schedule/`.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T015-legacy-schedule-mapping

**Built (`android/engine/src/main/kotlin/dev/trening/engine/schedule/Schedule.kt`, package `dev.trening.engine.schedule`):** port of `schedule.ts`: `validateSchedule(schedule, elbowMode)`, `slotOrder(schedule, weekStart)`, `mapWeek(templateWeek, schedule, weekIndex, MapWeekOptions)`, `isNearFailureBlock`, `deHeavyBlock` / `deHeavyDay`, `emomOnlyDay`, `enforceMinEmom(block, min)`, `slotModifiers(SlotCaps)` (returns `PartialModifiers`, `NONE` without caps), `composeModifiers(a, b)` and the constants (`PRE_HEAVY_PULL_CAP`, `DE_HEAVY_*`, `PRE_HEAVY_MAX_GAP`, `ELBOW_MIN_EMOM_SEC`, `OMITTED_REASON`, `SCHEDULE_RULES`). Result types `MappedWeek`, `MappedDay`, `SlotOrder`, `SlotCaps`, `RestReason` are `@Serializable`. Errors are `EngineException("invalid_schedule", ...)` with the same messages as TS.

**Extension points:**
- T068 (legacy generator) picks the `TemplateWeek` (training / deload / without-AZ) and calls `mapWeek`; it then expands `MappedDay.templateDay` with `slotModifiers(day.caps)` (composed with the elbow modifiers through `composeModifiers`) and applies `enforceMinEmom(block, day.minEmomIntervalSec)` after the rest factor.
- T029 (day roles, SLOT provenance) wraps or extends `mapWeek`; it should not edit the legacy functions.
- A `Schedule` with a missing day reports "nepoznata vrednost za <dan>" (D132-engine): callers holding raw JSON drop unknown entries from the map.

**Decisions:** D132-engine "port rasporeda (`schedule/Schedule.kt`) (T015)".

**Deviations:**
- The ticket text says the "last upper slot alternates"; the code follows TS exactly: slots 1..k-1 are fixed by priority, the last slot rotates the remaining days (round robin by `weekIndex`), and with elbow `slot 3 = EMOM-only` and exactly 3 upper slots the rotation picks the first EMOM day.
- Fixture quirk: vector `slotOrder bez upper dana` in `parity/schedule.json` records a one-upper schedule in `input.schedule` but the TS call used a schedule with no upper day. `ScheduleParityTest` uses the schedule that was really passed (documented in the decision). The export script was not touched.
- Code vs. blocker notes (T004/T009/T010/T011): no differences found. Kotlin templates are still placeholders (T012-T014) and `expandBlock` is T020, so `ScheduleTest` reads template weeks from `parity/templates/*.json` and checks the rules on block specs and the `capPct` hook instead of expanded items.

**Follow-ups:**
- Fix `web/scripts/export-parity-fixtures.ts` so `slotOrder bez upper dana` records the schedule it really calls (then regenerate `schedule.json`, drop the special case in `ScheduleParityTest`). The script is the only allowed `web/` change; belongs with the owner of fixture export (T002 area, new ticket if wanted).
- T020/T068: re-run the "no heavy grip outside slot 1" checks on expanded items (TS test did this with `expandBlock`).

**How to verify (from `android/`):** `./gradlew preCommit` (green); `./gradlew :engine:test --tests 'dev.trening.engine.schedule.*'`. `ScheduleParityTest` runs all 639 vectors of `parity/schedule.json` (constants, `validateSchedule` incl. error codes and messages, `slotOrder`, `slotModifiers` cap, `deHeavyBlock`/`deHeavyDay`, `emomOnlyDay`, `enforceMinEmom`, `mapWeek` for all templates, deload, without-AZ, elbow and week starts); `ScheduleTest` ports `schedule.test.ts` plus edge cases. Kover line coverage of `schedule/` is about 99.7% (286/287).
