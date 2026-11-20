# T031 — Data area: macrocycle, cycle, tests & training max

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T006, T009
**Covers:** DB §3.2–3.4, §1.6, §5.6, §5.8, §5.9; D93, D97, D106; AT14 (query)

## What to build
The complete data area for these DB §3.2–3.4 tables, on T006's skeleton files: `macrocycle`, `macrocycle_revision`, `cycle`, `test_battery`, `test_observation`, `training_max_revision`.

For each table:
- all columns, enum converters and triggers;
- DAOs with the area's core queries: the active macrocycle and cycle, a battery with its observations, the current TM per base, open proposals, and DB §5.6 (next cycle's initial battery);
- mappers;
- Robolectric tests.

## Context for the agent
- Rules:
  - markers: one active macrocycle, one active cycle, `plan_marker` per macrocycle + sequence number, one open TM revision per base;
  - `version` columns for optimistic concurrency;
  - the full `cycle_status` set (D93);
  - `cycle.macrocycle_id` is NOT NULL (D97).
- `test_observation` is immutable once its battery is `locked` (`imm_test_observation_locked`); later corrections go through a TM revision. A retest battery is the next cycle's initial battery (`cycle.initial_battery_id`), never copied.
- Edit only T031-owned files; don't commit `schemas/` (D106).

## Acceptance criteria
- [x] Every column and `check:` in DB §3.2–3.4 exists.
- [x] Marker uniqueness is enforced (a second active cycle fails); the marker matches the status (trigger).
- [x] Editing an observation after its battery is locked aborts.
- [x] The DB §5.6 query returns the retest observations for the next cycle.
- [x] Mapper round-trips; Robolectric tests.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T031-data-macrocycle-cycle-tests

**Built (`android/data/src/main/kotlin/dev/trening/data/`):**
- `db/entity/`: `MacrocycleEntities.kt` (`macrocycle`, `macrocycle_revision`), `CycleEntity.kt`, `TestEntities.kt` (`test_battery`, `test_observation`, `training_max_revision`) now have every DB 3.2-3.4 column, enum columns typed with `:engine` enums (`MacrocycleStatus`, `CycleStatus`, `DecisionStatus`, `ChangeSource`, `ReasonCode`, `Goal`, `TemplateId`, `TestCode`, `TestProtocol`, `TestBatteryKind/Status`, `TestResultStatus`, `TestComparability`, `RetestReadiness`, `TmReason`) and the extra indices from DB 3.2-3.4. New `EntityMarkers.kt`: marker values derived from status (use it, never hand-pick a marker).
- `db/converter/MacrocycleConverters.kt`: area enum converters + `MacrocycleCodecs` (codes for triggers); `CommonConverters`/`CommonCodecs` got `TestCode` (shared; `Goal`, `ChangeSource`, `ReasonCode` come from T030, `DecisionStatus`/`RetestReadiness` from T033's `InjuryConverters`). Placeholder removed.
- `db/constraint/MacrocycleConstraints.kt`: all `chk_*` (enums, ranges, dates, JSON, markers vs status, `locked_at` vs status, observed reps/level exactly-one, `estimated_max >= observed_reps`) and `imm_macrocycle_revision_confirmed`, `imm_training_max_revision_confirmed`, `imm_test_observation_locked` (+ `_locked_new` for INSERT).
- `db/dao/`: `MacrocycleDao` (active macrocycle, current/open revision, state transition, `setCurrentRevision`, `decideRevision`), `CycleDao` (active cycle, planned cycles, state transition, cyclic refs, evaluation, DB 5.6 `initialObservations`), `TestDao` (battery + observations via `TestBatteryWithObservations`, lock/readiness/required codes, observation CRUD, current TM per base/date, open proposals, `decideTrainingMax`). Optimistic updates return 0 on a stale `version`.
- `db/mapper/MacrocycleMappers.kt`, `db/mapper/TestMappers.kt` (see D156-data).

**Extension points:** T034 (lock flow) uses `TestDao.updateBatteryState(... LOCKED, lockedAt)`, `CycleDao.setInitialBattery`, `decideTrainingMax`; T042/wizard use `MacrocyclePlan.toRevisionEntity` + `PlannedCycle.toCycleEntity`; other areas' tests can reuse `MacrocycleFixtures` (test) to get a cycle or battery. `TestCode` converter lives in `CommonConverters`; `DecisionStatus`/`RetestReadiness` in `InjuryConverters` (T032: do not redeclare).

**Decisions:** D156-data (see DECISIONS.md).

**Deviations:**
- `macrocycle.horizon_weeks` check stays `IN (12, 26, 52)` (DB) although `MacrocycleInput` allows any value >= 1; extended horizons live in `macrocycle_revision.horizon_weeks`.
- Added `imm_test_observation_locked_new` (no INSERT into a locked battery) and a few ranges DB does not list (factor_bp, template_week_cursor); logged in the decision.
- `planned_cycles_json` is the serialized engine `List<PlannedCycle>`, not the shape written in DB 3.2.
- `TreningDatabaseTest` (T006) was edited only to build entities through `MacrocycleFixtures`.

**Follow-ups:** JSON `json_valid` triggers on these tables only get executed on SQLCipher (T043 instrumented check); Robolectric tests verify their SQL text. Schema JSON not committed (D106).

**How to verify (from `android/`):** `./gradlew preCommit`; `./gradlew :data:testDebugUnitTest --tests '*Macrocycle*'` (`MacrocycleDataTest`: columns, markers, imm, DB 5.6, TM queries, optimistic concurrency; `MacrocycleMappersTest`: mapper and converter round-trips).
