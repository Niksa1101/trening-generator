# T061 — Restore pipeline

**Phase:** 07 — Elbow policy & daily screens
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T053
**Covers:** TECH §7.6, §7.7; DB §7.2 (restore steps); PRD F12.7, F12 PK; D99; AT29, AT30

## What to build
`RestoreBackupUseCase` and the Settings entry "Vrati iz backupa". Steps:
1. **Open and check:** open the document (`ACTION_OPEN_DOCUMENT`) and check the header. A newer format or schema → "Backup je napravila novija verzija aplikacije, ažuriraj aplikaciju".
2. **Decrypt** with the password. A wrong password or damaged file → "Pogrešna lozinka ili oštećen fajl". Local data is untouched either way.
3. **Validate** the payload: known tables, types, enum values and ranges.
4. **Build a temporary SQLCipher DB:**
   - new `dbKey`, created in the backup's schema version from `assets/schemas/<N>.json` (T043);
   - one transaction with `PRAGMA defer_foreign_keys = ON`, inserting every row with its original id;
   - `DbConstraints.reinstall`, then `foreign_key_check` and `integrity_check`;
   - Room migrations up to the current version.
5. **Preview:** backup date, schema version, number of cycles, last training. The user confirms.
6. **Swap** (crash-safe order, review T091, D127):
   1. wrap the new key into `db_key.bin.new` (`createKek()` → `encryptCipher()` → `wrap`);
   2. close the session and swap the DB files atomically (keeping `.pre-restore`) or `DatabaseOpener.rekey`;
   3. atomically rename `db_key.bin.new` to `db_key.bin`;
   4. create a new escrow;
   - `app_meta.restored_*`, audit `backup_restored` (`source = 'restore'`);
   - apply `preferences`;
   - the backup folder must be chosen again (SAF permission doesn't carry over).
7. **Cleanup:** leftover temporary files are deleted on the next start.

## Context for the agent
- All or nothing: until the swap succeeds, the current DB is untouched (TECH §7.6.6).
- First-start "Imam backup" and the `KljucNevazi` entry points are T070; this ticket provides the use case and the Settings entry.

## Acceptance criteria
- [x] AT29: export (T053) → restore into a fresh install (test DB) → identical tables including ids; Danas shows the same next step.
- [x] AT30: wrong password or corrupt file → clear message, local DB unchanged.
- [x] An exception during import leaves no partial data; leftover temp files are removed on the next start.
- [x] A newer format or schema is rejected before decryption.
- [x] Instrumented swap test on the emulator (emulator lock).
- [x] The restore reads the file as a stream and does not copy the whole body several times in memory (review T090, D114).
- [x] Snapshots and the restored payload are read with `EngineStorageJson` (D121).
- [x] Crash resilience: at the next start, `db_key.bin.new` together with `.pre-restore` means an unfinished restore: try the new DB with the `.new` key; if it does not open, restore `.pre-restore`. Test a crash after each of the steps 1–3.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T061-restore-pipeline

**Built.**
- `:data` `backup/BackupContainer`: `readHeader(InputStream)` and `readFrom(InputStream, password, schema)` (GCM, gunzip and JSON as a stream through `EngineStorageJson`, no whole-file or whole-plaintext array; the payload is returned only after the EOF/tag check). `verify` shares the same code.
- `:data` `restore/`: `RestoreSchema` (reads `assets/schemas/<N>.json`), `RestorePayloadValidator`, `RestoreDatabaseBuilder` (schema, constraints, one transaction with `defer_foreign_keys`, `foreign_key_check`/`integrity_check`), `RestoreStaging` + `RestoreStager` + `RestoreDatabases` (`SqlCipherRestoreDatabases` in production; the Room open applies migrations; preview; `finalize` writes `app_meta.restored_*` and the audit `backup_restored`), `RestoreSwap`/`RestoreFiles` (crash-safe swap and `settle`). `KeyManager.wrap/decryptCipher/unwrap` take an optional key file store (for `db_key.bin.new`); `AppPreferences.applyRestored`.
- `:app`: `RestoreBackupUseCase` (`inspect`, `prepare`, `commit`, `discard`; `commit` runs in the process scope), `RestoreViewModel`, `RestoreScreen` (route `Restore`, opened from the Settings hub entry "Vrati iz backupa"; strings in `strings_backup.xml`), `SessionManager.replaceDatabase`/`awaitClosed`, `KeystoreSessionOpener` (settles an unfinished restore, probes the new DB with the `.new` key, `openWithKey`), `AppContainer` (`restoreFiles`, `restoreSwap`, `restoreBackup`). `TgTextField` got a `visualTransformation` parameter (password).

**Extension points.**
- T070 (first start "Imam backup" and `KljucNevazi`): call `app.restoreBackup`; for `KljucNevazi` pass `recreateKek = true` to `commit` (the old key cannot be unwrapped anyway). `SessionManager.replaceDatabase` also works without an open session. The existing `Restore` route/screen is the UI for both; T070 only needs to open it.
- T069: the restore password becomes the backup password (`backup_pw.bin` + new escrow). `applyRestored` clears `backup_folder_uri`, so T069 must show "choose the folder again".
- T088 (next schema version): `RestoreDatabaseBuilder.open(constraintsFor)` must return the constraints of version N, and a restore round-trip test per schema version is still needed (only v1 exists, so the migration step of restore runs with an empty migration list).

**Decisions.** D185 (backup: restore flow, crash-safe swap, session replacement, password), see `DECISIONS.md`.

**Deviations / notes.**
- No `createKek()` in the normal restore (it would replace the Keystore key and break the old `db_key.bin` before the swap is safe); only when the KEK is missing or `recreateKek` is requested.
- `.pre-restore` is deleted right after the key rename, not after the first unlock (the old key is overwritten by then, so the old DB would be useless).
- After the swap the new session is opened directly, so there is no second biometric prompt and the UI lands on Danas.
- Known gap: a crash between the key rename and the escrow write leaves the old escrow (see the decision).
- Not done: clearing the DataStore timer state or a running timer service on restore (T062 owns the timer/training integration).
- Room schema unchanged (no `1.json` change).
- Existing UI tests `AppNavigationTest` and `PodesavanjaHubTest` now map the `Restore` route to `RESTORE_SCREEN_TAG` (the placeholder is gone).

**Follow-ups.** T088: version-specific constraints and a restore round-trip per schema version. T070: wire the two entry points. T069: folder re-selection prompt after restore.

**How to verify** (from `android/`): `./gradlew preCommit`. Tests: `:data` `BackupStreamReadTest`, `RestoreSwapTest` (crash after each step), `RestorePayloadValidatorTest`, `RestoreRoundTripTest` (AT29 at data level: identical tables including ids, preview, `app_meta`, audit; invalid data rejected), `AppPreferencesRestoreTest`; `:app` `RestoreBackupUseCaseTest` (AT30: wrong password or corrupt file leaves local data untouched; crash after each swap step), `SessionManagerReplaceTest`, `SessionManagerCloseFailedTest`. Instrumented on `Pixel_9_Pro_XL` (emulator lock): `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.trening.app.feature.backup.RestoreSwapInstrumentedTest` (3 tests on real SQLCipher and a Keystore KEK without confirmation: full restore into the live DB, crash after each swap step with recovery through `KeystoreSessionOpener`, a corrupt `.new` key rolls back to the old DB); the full `:app` and `:data` instrumented suites are also green.
