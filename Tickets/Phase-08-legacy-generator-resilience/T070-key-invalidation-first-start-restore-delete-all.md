# T070 — Key invalidation, first-start restore & delete all data

**Phase:** 08 — Legacy generator & resilience
**Status:** done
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
- [x] AT32 (instrumented, emulator lock): deleting the DB key alias → `KljucNevazi` opens, no crash.
- [x] Escrow unlock with the correct password restores access to the same data; a wrong password changes nothing.
- [x] The DB file is never deleted without option (c) or a successful restore (tests).
- [x] Delete-all leaves a clean first start; the dialog text mentions the Drive files.
- [x] `KljucNevazi` opens only when `DbOpenFailure.needsRecovery == true`; `NotAuthenticated`, `KeystoreUnavailable`, `SchemaMismatch` and `KeyFileWriteFailed` never offer "Počni od nule" (T034 handles them; test).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-23, branch ticket/T070-key-invalidation-restore-delete-all

**Built (`android/`, `:app` package `dev.trening.app`, `:data` package `dev.trening.data`).**
- `feature/kljuc/`: `KljucNevaziRecoveryScreen.kt` (`KljucNevaziRecovery`, `KljucNevaziContent`, `RecoveryStoreHolder`), `KljucNevaziViewModel`, `KljucNevaziUseCase` (`options`, `unlockWithPassword`, `startOver`), `DataEraser` + `AppDataEraser`, `strings_kljuc.xml`. `LockGate` shows it for `LockState.Recovery` (no session, not through NavHost); the graph route `KljucNevazi` stays a placeholder for TECH 5.5 (unreachable, D139).
- (a) escrow unlock: `SessionManager.recover` and `SessionOpener.recover` (`KeystoreSessionOpener`: probe-open the existing DB with the escrow key, then `createKek`, one prompt, `wrap`, open). Wrong password or a key that does not open the DB changes nothing. (b) `RestoreContent` is now a shared composable (`RestoreScreen` for Settings, `KljucNevaziRecovery` for recovery with `recreateKek`); first-start "Imam backup" is the existing T034 `restoreHandoff` (verified, unchanged). (c) typed "OBRIŠI", then `SessionManager.replaceDatabase` + `DataEraser`.
- Delete all: `:data` `security/LocalDataWipe` (DB + `-wal`/`-shm`/temp/`.pre-*` files, whole `keys/` folder, Keystore aliases; database first), `KeyManager.keysDir`, `AppDataEraser` (cancel timer/WorkManager/notifications, wipe, `AppPreferences.clearAll`, release SAF permissions), `feature/podesavanja/{DeleteAllDataUseCase,DeleteAllViewModel,DeleteAllSection}` and a section on the Podaci screen (offer: encrypted backup into a chosen document or JSON export; then dialog with "cannot be undone / Drive files stay", typed "OBRIŠI", then biometrics). `AppContainer`: `dataEraser`, `kljucNevazi`, `deleteAllData`.
- Extension points: T069 and T084 add their own cancel steps to `AppContainer.dataEraser` `cancelSteps` if `WorkManager.cancelAllWork` / `NotificationManager.cancelAll` do not cover them (alarms are not cancelled generically). `KljucNevaziSessions`/`DataEraser`/`DbKeyProvider` are interfaces for tests.

**Decisions:** D197-security (KljucNevazi: options per failure, escrow recovery, restricted manual entry) and D198-security (delete all local data), see `DECISIONS.md`.

**Deviations / notes.**
- The manual "Oporavak pristupa" entry after three transient failures (T034/D159) is kept, but then `KljucNevazi` offers only restore: no password, no "Počni od nule". So `needsRecovery == true` is required for the destructive option, not for opening the screen at all (AC 5 interpreted that way; the use case also refuses `startOver` for `NotAuthenticated`, `KeystoreUnavailable`, `SchemaMismatch`, `KeyFileWriteFailed`, `KeyFileReadFailed`).
- `WrongKey` also offers the password option (it is indistinguishable from a damaged first page, D127); the probe-open makes it harmless.
- A failed deletion after the session was closed cannot show its message (the screen's ViewModel is gone and the gate shows the lock screen); data stay intact because the DB is deleted first. Errors before closing (cancelled biometrics, key unavailable, busy gate) are shown.
- `DataStore` is cleared, not deleted (single open instance per process).
- Room schema unchanged (no `1.json` change). No new dependency.
- `Settings` hub text for Podaci now says "Izvoz podataka u JSON i brisanje svih podataka".

**Follow-ups.** T069: after restore the backup folder is cleared (T061); also add its WorkManager unique-work cancel to `dataEraser` if it uses something other than `cancelAllWork`. T084: reminder alarms (AlarmManager) are not cancelled by `dataEraser`; add a step. T045 (real phone): `KljucNevazi` password unlock and delete-all with the real biometric prompt and a real removed screen lock are not verified (emulator has no screen lock, D127); the instrumented tests use a no-confirmation test KEK.

**How to verify** (from `android/`): `./gradlew preCommit`. Unit/Robolectric: `:data` `LocalDataWipeTest`; `:app` `KljucNevaziUseCaseTest`, `SessionManagerRecoverTest`, `AppDataEraserTest`, `DeleteAllDataUseCaseTest`, `KljucNevaziScreenTest`, `KljucNevaziStartOverDialogTest`, `DeleteAllSectionTest`, `LockGateTest`. Instrumented on `Pixel_9_Pro_XL` (emulator lock): `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.package=dev.trening.app.feature.kljuc` (AT32: deleted Keystore alias opens `KljucNevazi` without a crash and without deleting the DB; escrow unlock restores the same rows under a new key; wrong password changes nothing; delete-all leaves a clean first start); the full `:app` instrumented suite also passed (27 tests, 3 skipped for lack of a screen lock).
