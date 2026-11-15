# T006 — Data skeleton: entity graph, database shell & constraint framework

**Phase:** 02 — Foundations
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T001
**Covers:** DB §1 (all), §3 (structure only), §6.1, §6.3; TECH §3.2, §5.2 (DataStore), §6.2 (lock timeout); D89–D92, D96, D104, D105, D106

## What to build
The structural skeleton of `:data`, so the four data-area tickets (T030–T033) can run in parallel on separate files:
- one entity class per DB §3 table, with only its structural columns: PK, FK columns, `@ForeignKey`s with CASCADE / RESTRICT / SET NULL per DB §1.7, indices, marker columns (DB §1.6), `version`, `created_at` / `updated_at`;
- `TreningDatabase` at version 1, registering **all** entities and one DAO per area (DB §1.1 names, minimal content);
- per-area TypeConverter holders registered on the database;
- the `DbConstraints` framework: `Constraint(table, name, condition, columns)` and `reinstall(db)`, which drops all `chk_*`/`imm_*` triggers and recreates them from code; one constraint file per area, aggregated;
- `onCreate`: seed `app_meta` and install triggers. `onOpen`: `PRAGMA foreign_keys = ON` and `secure_delete = ON`;
- common converters: `Instant` ↔ epoch ms, `LocalDate` ↔ `YYYY-MM-DD`, and a generic enum-code converter helper that throws on an unknown code;
- a Preferences DataStore holding **every** non-secret key from DB §1.10 / D96, with typed accessors and defaults:
  - lock timeout (D104 options, default 5 min), sound, vibration, keep screen on;
  - reminder plan;
  - backup folder URI and backup mode (folder / file-by-file), `backupDue`, last backup success and last attempt (time, file name, outcome, reason);
  - timer state;
- a Robolectric test database factory on plain SQLite.

## Context for the agent
- **Ownership after this ticket** (leave a short `// T03x` marker in each file):
  - T030: DB §3.1 and §3.10 (app, profile, rule_config, audit);
  - T031: §3.2–3.4 (macrocycle, cycle, tests, training max);
  - T032: §3.5–3.6 (plan, session);
  - T033: §3.7–3.9 (injury, recovery, specialization).
- Skeleton columns must compile and satisfy FKs. Use nullable or defaulted columns where the full definition comes later. Cyclic references (`macrocycle.current_revision_id`, `cycle.current_plan_version_id`, `cycle.initial_battery_id`) are nullable (DB §1.7).
- Enum columns are added by the area tickets (the enums live in `:engine`, D100), not here.
- D106: don't commit `android/data/schemas/` (exclude generated JSON from your commit).
- Package layout per DB §1.1 / TECH §3.2 (`db/{entity,dao,converter,constraint,migration}`, `repo`, `mapper`, `tx`, `security`, `backup`, `prefs`).

## Acceptance criteria
- [x] Every table in DB §3 has an entity registered in `TreningDatabase` v1; `assembleDebug` passes.
- [x] Robolectric tests:
  - a fresh DB has the `app_meta` row with id 1;
  - `foreign_keys` and `secure_delete` are on;
  - `reinstall` run twice leaves the same trigger set;
  - a sample `chk_` trigger aborts an invalid insert.
- [x] Deleting a RESTRICT parent with a child fails; deleting a `plan_version` cascades to its weeks, days, blocks and items.
- [x] The enum converter helper throws on an unknown code.
- [x] Every DataStore key exists with its default and has a read/write unit test.
- [x] Ownership markers are present; completion notes list which ticket owns which file.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-15, branch ticket/T006-data-skeleton

**Built (all under `android/data/`):**
- `db/entity/`: all 34 DB §3 tables as skeleton entities (PK, FKs with DB §1.7 delete rules, DB §1.6 marker columns and unique indices, `version`, timestamps, plus the columns that unique indices need). Registered in `TreningDatabase` (`@Database` v1, `exportSchema = true`). Enum columns are `String` for now; the area tickets switch them to `:engine` enums.
- `TreningDatabase.kt` (+ `builder(...)` / `inMemoryBuilder(...)` for T019 to add `openHelperFactory`), `TreningDatabaseCallback.kt` (`onCreate`: triggers + `app_meta` seed with injected `Clock` and id generator; `onOpen`: `foreign_keys` and `secure_delete` ON).
- `db/dao/`: `ProfileDao`, `AuditDao`, `MacrocycleDao`, `CycleDao`, `TestDao`, `PlanDao`, `SessionDao`, `InjuryDao`, `BackupDao` (insert-only, add queries at the end).
- `db/converter/`: `CommonConverters` (`Instant` <-> epoch ms, `LocalDate` <-> `YYYY-MM-DD`), `EnumCodec` / `enumCodec<E> { it.code }` (throws `UnknownEnumCodeException` on an unknown code), per-area holders `ProfileConverters`, `MacrocycleConverters`, `PlanConverters`, `InjuryConverters` (each with a placeholder converter, see D116-data skeleton).
- `db/constraint/`: `Constraint(table, name, condition, columns, events)`, `ConstraintSql` helpers (`notIn`, `notBetween`, `badDate`, `badJson`, `badMarker`), `DbConstraints.reinstall(db, constraints = all)` (drops every `chk_*`/`imm_*` trigger and recreates from code, one transaction), one file per area aggregated in `DbConstraints.all`. The skeleton only has the three singleton checks (`chk_app_meta_singleton`, `chk_training_profile_singleton`, `chk_wizard_draft_singleton`).
- `db/migration/Migrations.kt`: empty `ALL` (T043).
- `prefs/`: `PreferenceKeys` (every key), `AppPreferences` (typed `Flow` reads with defaults, `suspend` writes, `from(context)`), `PreferenceModels.kt` (`LockTimeout`, `BackupMode`, `BackupOutcome`, `ReminderPlan`, `TimerState`, last backup success / attempt).
- Test infra: `src/test/.../db/TestDatabases.kt` (Robolectric in-memory Room on plain SQLite with the production callback) and `prefs/InMemoryPreferencesStore.kt`.

**File ownership after this ticket** (each file has a `// T03x` marker):
- T030: `ProfileEntities.kt`, `AuditEntities.kt`, `ProfileConverters.kt`, `ProfileConstraints.kt`, `ProfileDao.kt`, `AuditDao.kt`.
- T031: `MacrocycleEntities.kt`, `CycleEntity.kt`, `TestEntities.kt`, `MacrocycleConverters.kt`, `MacrocycleConstraints.kt`, `MacrocycleDao.kt`, `CycleDao.kt`, `TestDao.kt`.
- T032: `PlanEntities.kt`, `SessionEntities.kt`, `PlanConverters.kt`, `PlanConstraints.kt`, `PlanDao.kt`, `SessionDao.kt`.
- T033: `InjuryEntities.kt`, `RecoveryPhaseEntity.kt`, `SpecializationEntities.kt`, `InjuryConverters.kt`, `InjuryConstraints.kt`, `InjuryDao.kt`.
- T043: `Migrations.kt`. T053/T061: `BackupDao.kt`.
- Shared, append-only: `TreningDatabase.kt` (entity list, DAO accessors), `TreningDatabaseCallback.kt`, `CommonConverters.kt`, `EnumCodec.kt`, `Constraint.kt`, `ConstraintSql.kt`, `DbConstraints.kt`, `prefs/*`.

**Extension points:**
- A new trigger: add a `Constraint(...)` to your area's `*Constraints.all`. `condition` is true when the row is INVALID; `imm_*` uses `events = setOf(UPDATE, DELETE)` and `OLD.*`. No other file changes.
- An enum column: `private val codec = enumCodec<X> { it.code }` in your converter holder, `@TypeConverter` pair using `encodeNullable` / `decodeNullable`; delete the holder's placeholder. For the trigger use `ConstraintSql.notIn(col, codec.codes)`.
- Tests: `TestDatabases.inMemory()` (JUnit 4 + `@RunWith(RobolectricTestRunner::class)`; JUnit 5 for plain JVM tests). Insert order for a plan chain is in `TreningDatabaseTest.insertChain()` (`rule_config` first, because `rule_config_id` is NOT NULL where DB says so).
- DataStore: add a key to `PreferenceKeys` (+ `ALL`, and `BACKED_UP` if it should go in a backup), accessor in `AppPreferences`.

**Decisions:** D116, D117 and D118 entries at the end of `DECISIONS.md`: skeleton and ownership, JSON checks not testable in Robolectric (SQLite 3.32 has no `json_valid`; use `DbConstraints.withoutJson`), DataStore keys and in-memory test store.

**Deviations / notes:**
- Robolectric's SQLite has no JSON functions, so `json_valid` checks are skipped in Robolectric databases (`DbConstraints.withoutJson`). T030-T033 must verify JSON triggers via `createSql()` text tests; T043's instrumented SQLCipher test must verify they execute (and that the SQLCipher build has JSON).
- DataStore 1.1.7 on Windows JVM fails the second write to a file (`File.renameTo`), so JVM tests use `InMemoryPreferencesStore`.
- `android/data/schemas/1.json` is generated by the build but not committed and not in `.gitignore` (D106: T043 commits it). Do not `git add -A`.
- Room rejects a `@TypeConverters` holder without converter methods; hence the placeholder converters.
- Single-class files are named after the class (ktlint): `CycleEntity.kt`, `RecoveryPhaseEntity.kt`.

**Follow-ups:** T030 should add the `imm_state_transition` / `imm_audit_log` triggers and the remaining DB §3.1/§3.10 checks; T043 must add the migration-time `reinstall` call and the SQLCipher JSON check; T019 sets `openHelperFactory` on `TreningDatabase.builder(...)` (the callback is already attached there).

**How to verify (from `android/`):**
- `./gradlew preCommit` is green (ktlintCheck, lintDebug, test, `:engine:koverVerify`, `:app:checkNoInternet`).
- `./gradlew :data:testDebugUnitTest`: 39 tests in `TreningDatabaseTest` (34 tables, `app_meta` id 1, PRAGMAs, RESTRICT, `plan_version` cascade, markers, singleton `chk_` abort), `DbConstraintsTest` (`reinstall` twice gives the same trigger set, stale triggers dropped, `chk_`/`imm_` aborts), `ConstraintTest`, `ConvertersTest` (enum helper throws on unknown code), `AppPreferencesTest` (every key default + read/write).
