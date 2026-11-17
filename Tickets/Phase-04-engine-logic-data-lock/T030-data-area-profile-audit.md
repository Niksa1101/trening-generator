# T030 — Data area: profile, settings, rule config & audit

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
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
- [x] Every column and every `check:` in DB §3.1 and §3.10 exists (test walks the trigger list).
- [x] Triggers reject invalid enums, ranges, date formats and JSON; singletons reject `id ≠ 1`; update or delete on audit rows aborts.
- [x] `rule_config` inserts dedupe by hash; one current tolerated reference per exercise + variant.
- [x] Mapper round-trips to engine types (profile, schedule JSON, restrictions, tolerated references, overrides).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T030-data-area-profile-audit

**Built (all under `android/data/src/main/kotlin/dev/trening/data/db/`):**
- `entity/ProfileEntities.kt`, `entity/AuditEntities.kt`: every column of the ten tables (DB 3.1, 3.10) with `:engine` enums (D100) and DB defaults as `@ColumnInfo(defaultValue)`; `equipment_item` and `user_restriction` got the DB indices. `wizard_draft.step` is `WizardStep` (D103).
- `converter/CommonConverters.kt` (+ `CommonCodecs`): converters for the enums shared between areas (`Goal`, `ChangeSource`, `DataSource`, `BodyRegion`, `ReasonCode`); `converter/ProfileConverters.kt` (+ `ProfileCodecs`): the enums only T030 uses. Placeholder converter deleted.
- `constraint/ProfileConstraints.kt`: 71 `chk_*`/`imm_*` constraints (every DB `check:`, plus `imm_rule_config`, `imm_state_transition`, `imm_audit_log`); `ConstraintSql` got `notBool`, `badLength`, `badCode`.
- `dao/ProfileDao.kt` (abstract class): app_meta restore marker, profile (+ version bump, Flow), equipment (available, dumbbell loads, retire), restrictions (active on a date, end), tolerated references (current, history, `replaceToleratedReference`), wizard draft (+ version bump, delete), body metric (upsert per day), `rule_config` (`ensureRuleConfig` dedupes by hash). `dao/AuditDao.kt`: idempotency lookup/`insertStateTransitionIfAbsent`, audit queries by entity, transition, event, date.
- `mapper/`: `ProfileMapper.kt` (`TrainingProfile`, `ScheduleJson`, `toRuleOverrides`), `RestrictionMapper.kt` (`Restriction`, `ToleratedVolume`), `RuleConfigMapper.kt` (`ruleConfigEntity`, `toEffectiveConfig`, `toOverrides`), `AuditDetails.kt` (type-safe `details_json`: only ids and short codes, no numbers/free text).

**Extension points for later tickets:**
- Commands (T034, T051, T057...): `AuditDao.stateTransitionByKey` then `insertStateTransition` + `insertAuditLogs` in one `withTransaction`; build `details_json` only with `AuditDetails.of { ... }`.
- Any ticket that needs a `rule_config_id`: `profile.ensureRuleConfig(ruleConfigEntity(overrides, now))`.
- T031-T033: do NOT add converters for `Goal`, `ChangeSource`, `DataSource`, `BodyRegion`, `ReasonCode` in your own holder; they are in `CommonConverters`, codecs in `CommonCodecs` for your `*Constraints`.

**Decisions:** D154 (data: profile, equipment, wizard, rule_config and audit area).

**Deviations / notes:**
- DB column is `details_json`; the ticket text calls it `metadata`. Followed DB.
- Extra constraints beyond the DB `check:` lines (listed in the decision): `imm_rule_config`, `chk_tolerated_reference_superseded`, `chk_user_restriction_hang_target`, details size limit, non-empty keys/codes.
- `TreningDatabaseTest` (T006) now compares the installed trigger set with `DbConstraints.withoutJson` (JSON checks cannot exist on Robolectric SQLite, D117); before T030 there were no JSON constraints.
- JSON triggers (`json_valid`) are not executed here (D117): `ProfileConstraintsTest` checks their SQL and the list of all 7 JSON columns; T043's SQLCipher test must execute them.
- `android/data/schemas/` not committed (D106); no entity change affects an already committed schema.
- Code vs blocker notes: no differences found.

**Follow-ups:** T043 (JSON trigger execution on SQLCipher, schema JSON); T031-T033 must use `CommonCodecs` as above. `tolerated_reference.exercise_code` / `user_restriction.target_code` are validated only in the mappers (catalog lives in `:engine`), not by a trigger.

**How to verify (from `android/`):** `./gradlew :data:testDebugUnitTest` (`ProfileAreaDaoTest` 17, `ProfileConstraintsTest` 9, `ProfileMappersTest` 12, `AuditDetailsTest` 4) and `./gradlew preCommit`.

