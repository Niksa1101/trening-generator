# T006 — Data skeleton: entity graph, database shell & constraint framework

**Phase:** 02 — Foundations
**Status:** in-progress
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
- [ ] Every table in DB §3 has an entity registered in `TreningDatabase` v1; `assembleDebug` passes.
- [ ] Robolectric tests:
  - a fresh DB has the `app_meta` row with id 1;
  - `foreign_keys` and `secure_delete` are on;
  - `reinstall` run twice leaves the same trigger set;
  - a sample `chk_` trigger aborts an invalid insert.
- [ ] Deleting a RESTRICT parent with a child fails; deleting a `plan_version` cascades to its weeks, days, blocks and items.
- [ ] The enum converter helper throws on an unknown code.
- [ ] Every DataStore key exists with its default and has a read/write unit test.
- [ ] Ownership markers are present; completion notes list which ticket owns which file.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-15, branch ticket/T006-data-skeleton

_(filled in by the agent when done)_
