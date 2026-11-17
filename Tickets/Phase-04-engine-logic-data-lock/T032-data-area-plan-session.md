# T032 — Data area: plan & session

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T006, T009
**Covers:** DB §3.5–3.6, §1.4 (bp, grams), §1.6, §5.2, §5.3, §5.4 (tables); D91, D106

## What to build
The complete data area for these DB §3.5–3.6 tables, on T006's skeleton files: `plan_version`, `plan_version_training_max`, `plan_week`, `plan_day`, `plan_block`, `plan_item`, `session`, `set_log`, `plan_adjustment`, `readiness_log`, `rehab_log`. It includes:
- all columns, converters and triggers;
- DAO queries:
  - the current plan day for a date;
  - the week of a cycle;
  - the session-layer snapshot of a session;
  - the set upsert (DB §5.3 SQL, idempotent);
  - adjustments for a day;
- mappers between engine plan types (`Generated*`, week plans, `Modification` → `provenance_json`) and entities; percentages are stored in basis points, weights in grams;
- Robolectric tests.

## Context for the agent
- **Three plan levels (D91):**
  - baseline = `plan_version` 1;
  - the current day = `plan_day` with `layer = 'plan'` and `current_marker = 1`;
  - the session snapshot = a copy with `layer = 'session'`;
  - `set_log` points only at the session layer.
- A started snapshot is immutable, except for the safety cancel columns (`cancelled_from_set`, `cancel_reason_code`).
- `inputs_json` is stored as a raw string (DB §1.5), never re-serialized.
- Edit only T032-owned files; don't commit `schemas/` (D106).

## Acceptance criteria
- [ ] Every column and `check:` in DB §3.5–3.6 exists.
- [ ] The set upsert is idempotent (the same `plan_item_id` + `set_index` twice gives one row).
- [ ] Editing a started snapshot aborts, except the safety cancel columns.
- [ ] The CASCADE composition works; `current_marker` is unique per cycle + date; `session.local_date` is unique.
- [ ] A day from a parity `GeneratedPlan` round-trips through the mappers unchanged.
- [ ] Snapshots (`plan_item` / session snapshot JSON) are read with `EngineStorageJson`, not the strict `EngineJson` (D121).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T032-data-plan-session
