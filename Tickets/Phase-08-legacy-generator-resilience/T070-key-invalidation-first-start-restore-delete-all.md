# T070 — Key invalidation, first-start restore & delete all data

**Phase:** 08 — Legacy generator & resilience
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T034, T061, T092
**Covers:** PRD §9, F12.7, F11 (Podaci: brisanje); TECH §6.2 ("Imam backup"), §6.4, §6.7; DB §7.3; D86; AT32

## What to build
**`KljucNevazi` screen**, shown for every T019 open failure (invalidated key, missing or corrupt key file, wrong key, corrupt DB). The app never crashes. Three options:
- **(a) Unlock with the backup password:** escrow → `dbKey` → a new Keystore key, with no data lost. Offered only when the problem is the Keystore key and an escrow exists.
- **(b) Restore from backup** (T061).
- **(c) Start over:** typed confirmation "OBRIŠI".

The existing DB file is kept until the user picks (c) or a restore succeeds.

**First start "Imam backup":** goes to restore before onboarding.

**Settings → "Obriši sve podatke":**
1. Offers an export first.
2. A dialog says clearly that it can't be undone and that backup files on Drive stay; typed confirmation and biometric.
3. Cancels workers, alarms and the timer service.
4. Closes and deletes the DB with `-wal` / `-shm`.
5. Deletes the Keystore aliases, DataStore and wrapped blobs, and releases the SAF permissions.

The next start is a clean first start.

## Acceptance criteria
- [ ] AT32 (instrumented, emulator lock): deleting the DB key alias → `KljucNevazi` opens, no crash.
- [ ] Escrow unlock with the correct password restores access to the same data; a wrong password changes nothing.
- [ ] The DB file is never deleted without option (c) or a successful restore (tests).
- [ ] Delete-all leaves a clean first start; the dialog text mentions the Drive files.
- [ ] `KljucNevazi` opens only when `DbOpenFailure.needsRecovery == true`; `NotAuthenticated`, `KeystoreUnavailable`, `SchemaMismatch` and `KeyFileWriteFailed` never offer "Počni od nule" (T034 handles them; test).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-23, branch ticket/T070-key-invalidation-restore-delete-all
