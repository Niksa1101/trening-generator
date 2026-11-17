# T030 — Data area: profile, settings, rule config & audit

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T006, T009
**Covers:** DB §3.1, §3.10, §1.5, §1.6, §1.9; D89–D92, D94, D103, D106

## What to build
The complete data area for these DB §3.1 and §3.10 tables, built on T006's skeleton files: `app_meta`, `training_profile`, `equipment_item`, `user_restriction`, `tolerated_reference`, `wizard_draft`, `body_metric`, `rule_config`, `state_transition`, `audit_log`.

For each table:
- all columns;
- enum converters (enums from `:engine`, D100);
- `chk_*` and `imm_*` triggers in this area's constraint file;
- DAO queries;
- mappers to and from engine types;
- Robolectric DAO tests.

## Context for the agent
- `wizard_draft.step` uses the D103 values (`goals … backup`; no `confirm`).
- Table rules:
  - singletons (`app_meta`, `training_profile`, `wizard_draft`) enforce `id = 1`;
  - `rule_config` is content-addressed (unique hash, dedup);
  - `tolerated_reference` has one current row per exercise + variant (`current_marker`);
  - `state_transition` and `audit_log` are append-only (`imm_*`), with a unique idempotency key;
  - audit `metadata` never holds health values.
- Edit only the files T006 marked for T030. Don't commit `android/data/schemas/` (D106).

## Acceptance criteria
- [ ] Every column and every `check:` in DB §3.1 and §3.10 exists (test walks the trigger list).
- [ ] Triggers reject invalid enums, ranges, date formats and JSON; singletons reject `id ≠ 1`; update or delete on audit rows aborts.
- [ ] `rule_config` inserts dedupe by hash; one current tolerated reference per exercise + variant.
- [ ] Mapper round-trips to engine types (profile, schedule JSON, restrictions, tolerated references, overrides).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T030-data-area-profile-audit
