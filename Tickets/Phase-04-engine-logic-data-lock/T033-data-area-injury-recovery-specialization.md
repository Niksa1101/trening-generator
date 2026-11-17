# T033 — Data area: injury, recovery & specialization

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T006, T009
**Covers:** DB §3.7–3.9, §1.6, §5.5, §5.7; D93, D106

## What to build
The complete data area for these DB §3.7–3.9 tables, on T006's skeleton files: `injury_state`, `phase_decision`, `pain_log`, `safety_event`, `recovery_phase`, `specialization_target`, `accessory_progress`. It includes:
- all columns, converters and triggers;
- DAOs:
  - the active injury per region;
  - open phase decisions;
  - pain logs by date and moment (natural-key upsert);
  - unresolved safety events;
  - recovery phases per cycle, including the DB §5.7 overlap guard query;
  - active specialization targets;
  - open accessory proposals;
- mappers and Robolectric tests.

## Context for the agent
- Rules:
  - one active injury episode per region;
  - one open decision per injury state + phase kind;
  - `pain_location` is NOT NULL (`opste` for non-elbow regions) so the unique key works;
  - `safety_event` has no override columns;
  - `recovery_phase.merged_into_id` records merges;
  - a specialization priority change is a new row; the old one is deactivated and its history kept.
- Edit only T033-owned files; don't commit `schemas/` (D106).

## Acceptance criteria
- [x] Every column and `check:` in DB §3.7–3.9 exists.
- [x] A second active injury for the same region fails; the pain-log upsert is idempotent per natural key.
- [x] The overlap guard query returns 0 after a merge and > 0 for two overlapping scheduled phases (test).
- [x] Mapper round-trips; Robolectric tests.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T033-data-area-injury-recovery-specialization

**Built (all under `android/data/src/main/kotlin/dev/trening/data/db/`):**
- `entity/InjuryEntities.kt`, `RecoveryPhaseEntity.kt`, `SpecializationEntities.kt`: every column from DB 3.7-3.9, enum columns are `:engine` types, markers default from status (`active_marker`/`open_marker` match the status, DB 1.6), missing indices added (`phase_decision` status/decided_at, `recovery_phase` cycle/planned_start, `accessory_progress` status/effective_from).
- `converter/InjuryConverters.kt` (+ `InjuryCodecs`): converters for the T033 enum types; `BodyRegion`/`ChangeSource`/`ReasonCode` come from T030's `CommonConverters`.
- `constraint/InjuryConstraints.kt`: all `chk_*` triggers (enums, ranges, dates, markers, JSON, cross-column rules, see D155).
- `dao/InjuryDao.kt`: the queries listed in the ticket (active injury, open decisions, pain-log natural-key upsert `upsertPainLogByKey`, unresolved safety events, recovery phases per cycle + `overlappingRecoveryPhasePairs` (DB 5.7 guard), active specialization targets + `deactivateSpecializationTarget`, open accessory proposals, current accessory per date) plus `Flow` variants for the UI lists.
- `mapper/InjuryMapper.kt`, `mapper/SpecializationMapper.kt`: `PhaseProposal` <-> `PhaseDecisionEntity` (+ `PhaseEvidence` JSON), history entries, pain log <-> `PainLogEntry`, `SafetySymptoms`, specialization target / accessory <-> engine models, `changedDimensions` (single-dimension jump check).

**Extension points:** services/`tx/` compose these single-row DAO calls inside one Room transaction (activate injury DB 5.5; merge deloads DB 5.7: update survivor, mark other `merged` + `merged_into_id`, then assert `overlappingRecoveryPhasePairs == 0`; priority change: `deactivateSpecializationTarget` then insert). T040 adds a `RecoveryPhase` engine mapper (no engine model exists yet). `InjuryTestFixtures` is the only test file that builds other areas' parent rows (`rule_config`, `cycle`, `plan_version`).

**Decisions:** D155-data.

**Deviations / notes:**
- `DecisionStatus` and `RetestReadiness` converters live in `InjuryConverters` because T031 was not merged yet; whichever of T031/T033 rebases second must delete the duplicate (Room rejects two converters for one type). Noted in D155.
- `phase_decision.from_phase`/`to_phase` are `String` (L or P codes by `phase_kind`); `exercise_code` columns are `String`.
- JSON triggers (`chk_phase_decision_evidence`, `chk_recovery_phase_json`, `chk_safety_event_symptoms`) are not executed under Robolectric (D117); their SQL is asserted in `InjuryAreaTest` and the symptoms CASE expression was checked on plain SQLite. T043's SQLCipher test must run them.
- Tests do not create `session`/`readiness_log` rows (FKs are SET NULL; T032 covers session chains).
- Schema JSON not committed (D106).

**Follow-ups:** T040 (RecoveryPhase mapper to the engine type, `constraints_json`/`reasons_json` shape); T034/tx tickets (transactions for DB 5.5 and 5.7 using these DAO calls); T043 (run JSON triggers on SQLCipher; commit `1.json`).

**How to verify (from `android/`):** `./gradlew :data:testDebugUnitTest --tests 'dev.trening.data.db.Injury*'` (`InjuryAreaTest` 27 tests, `InjuryMapperTest` 10); `./gradlew preCommit`.
