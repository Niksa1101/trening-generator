# T043 — Freeze Room schema v1 & migration safety

**Phase:** 05 — Safety engine & schema freeze
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T019, T030, T031, T032, T033
**Covers:** DB §6.1, §1.5, §7.2 (table order); TECH §7.6 (schema assets), §7.7, §10.6; D90, D106

## What to build
Schema v1 becomes final, and the migration machinery exists before any real data:
- **Schema export:** commit `android/data/schemas/.../1.json`, and package the same schema as an asset (`assets/schemas/1.json`) for restore (T061).
- **Constraint completeness test:** every `check:` in DB §3 exists as a trigger, and enum triggers are generated from the Kotlin enums.
- **Migration baseline:** a `MigrationTestHelper` baseline that creates v1 from the JSON, inserts representative rows, validates, and checks the `chk_*`/`imm_*` set, `foreign_key_check` and `integrity_check`. Future migrations plug into it.
- **Pre-migration copy:** `trening.db.pre-v<n>` is made before any migration; on failure the copy is restored and an error screen hook is raised. This is wired into `DatabaseOpener` (T019).
- **No destructive fallback:** `fallbackToDestructiveMigration` is absent (a test or Lint check guards it).
- **Backup table order:** a constant with the DB §7.2 order, and a test that it covers every table except the D99 exclusions.
- **`SessionContainer`** exposes every DAO.
- **Instrumented smoke test:** a SQLCipher DB with all tables, clean `foreign_key_check` and `integrity_check`.

## Context for the agent
- From here on, D106 applies: entity changes regenerate `1.json` in the changing ticket; Room version stays 1 until T088.
- The four area tickets are the input. If they disagree with DB.md, record the gap and fix it here, in favour of DB.md unless a decision says otherwise.

## Acceptance criteria
- [x] `1.json` and the asset are committed and identical.
- [x] The constraint completeness test passes.
- [x] The `MigrationTestHelper` baseline test passes.
- [x] Pre-migration copy and restore-on-failure are tested (simulated failing migration).
- [x] The table-order constant matches DB §7.2 and covers all tables minus exclusions.
- [x] Instrumented SQLCipher smoke test passes (emulator lock, README §7).
- [x] `android/data/schemas/` is removed from `.gitignore` and `1.json` is committed (it was ignored until now, D106, T090).
- [x] The instrumented test from T019 (`foreign_keys` and `secure_delete` on the writing and the reading connection) is part of the frozen suite, next to the SQLCipher `json_valid` check (review T090).
- [x] Definition of done (README §4).

## Completion notes
`android/data/schemas/dev.trening.data.db.TreningDatabase/1.json` is the Room export. Gradle packages the same bytes at `assets/schemas/1.json`. `BackupTableOrder.restore` supplies the DB §7.2 insertion sequence and both `plan_day` layers. `BackupTableOrder.export` supplies the unique table keys. `SessionContainerTest` checks that the session exposes every Room DAO.

Before SQLCipher starts writing a migration, `DatabaseOpener` creates an encrypted copy named with the source schema version. A migration or post-migration open failure closes SQLCipher and restores the copy. The existing schema-error screen is the hook for manual backup. T053 supplies the backup action and removes the retained migration copy after the first successful export. See D167.

`SchemaBaselineTest` validates and opens the Room v1 export with representative rows. `SchemaConstraintsTest` checks DB §3 against the trigger declarations. `DatabaseOpenerTest` checks the packaged asset, SQLCipher JSON checks, triggers, integrity, and reading and writing PRAGMAs. `MigrationBackupTest` exercises both transaction failure and failure after the migration committed.

Verification from `android/`: `.\gradlew.bat preCommit :data:connectedDebugAndroidTest`. The `KeyManagerTest.produkcijskiKljucKeyInfo` case requires a phone PIN and is part of T045.
