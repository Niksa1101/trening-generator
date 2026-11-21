# T061 — Restore pipeline

**Phase:** 07 — Elbow policy & daily screens
**Status:** in-progress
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
- [ ] AT29: export (T053) → restore into a fresh install (test DB) → identical tables including ids; Danas shows the same next step.
- [ ] AT30: wrong password or corrupt file → clear message, local DB unchanged.
- [ ] An exception during import leaves no partial data; leftover temp files are removed on the next start.
- [ ] A newer format or schema is rejected before decryption.
- [ ] Instrumented swap test on the emulator (emulator lock).
- [ ] The restore reads the file as a stream and does not copy the whole body several times in memory (review T090, D114).
- [ ] Snapshots and the restored payload are read with `EngineStorageJson` (D121).
- [ ] Crash resilience: at the next start, `db_key.bin.new` together with `.pre-restore` means an unfinished restore: try the new DB with the `.new` key; if it does not open, restore `.pre-restore`. Test a crash after each of the steps 1–3.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T061-restore-pipeline
