# T053 — Backup export, password store & escrow

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T008, T034, T043
**Covers:** TECH §7.1–7.4, §6.3 (escrow); DB §7.2; PRD F12.2–F12.6; D75, D87, D99

## What to build
**`ExportBackupUseCase`:**
1. Calls `SessionManager.acquire()`.
2. Reads every table in **one read transaction**, in the D99 / DB §7.2 order, as raw values; adds `preferences`.
3. Builds the container with T008.
4. Writes through SAF, either in folder mode (`DocumentsContract.createDocument` creates a new dated file) or to a single document URI that the UI provides.
5. Reads the file back and verifies the header and GCM tag. Only then is the backup a success.
6. Records the status in DataStore (last success, last attempt and reason: folder unavailable, permission revoked, no space, verification failed).

**`BackupPasswordStore`:**
- set or change the password, with the T008 policy;
- stored wrapped by Keystore alias `trening.backup.kek.v1` in `noBackupFilesDir/keys/backup_pw.bin`. The alias has no per-use auth, requires an unlocked device, and isn't invalidated by biometric enrollment;
- the password is never shown or logged.

**Escrow:**
- `db_key_escrow.bin = AES-GCM(Argon2id(password, salt), dbKey)`, created or replaced whenever the password is set or changed.
- It needs the raw `dbKey`: ask for one `BiometricPrompt` unwrap (T019 / T034) at that moment, then wipe the key.

**Audit entries:** export and password change, without health data.

## Context for the agent
- Scheduling, settings UI, banners and notifications are T069; restore is T061.
- Never delete or overwrite an existing backup file (F12.4).

## Acceptance criteria
- [x] Export from a fixture DB gives a payload with every table in order and raw values; `*_json` columns are byte-identical (test).
- [x] A new dated name every time; an existing file is never overwritten.
- [x] Verification failure → failure status with its reason; revoked folder permission → failure "folder unavailable".
- [x] The escrow decrypts the `dbKey` with the password and fails with a wrong one.
- [x] Instrumented on the emulator: export into a local SAF folder succeeds and verifies (emulator lock).
- [x] The password never appears in logs (test over `Logx`).
- [x] The export streams: write to the destination as a stream and do not keep the whole file in memory several times (review T090, D114).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T053-backup-export-password-escrow

**Built.**
- `:data` `backup/`: `BackupContainer.writeTo(out, payload, password, ...)` (streaming: JSON written row by row, gzip, AES-GCM, 64 KiB chunks; `write` now wraps it) and `BackupContainer.verify(input, password, schema)` (re-reads the stored file as a stream, derives the key again, decrypts through gunzip to EOF so the GCM tag is checked, returns the header); `GcmStreams.kt` (Bouncy Castle `GCMBlockCipher`, same wire format as JCA, constant memory); `BackupDatabaseReader` (all 33 export keys in `BackupTableOrder.export` order, one read transaction, raw values, ordered by primary key); `BackupFailureReason` (codes stored in DataStore).
- `:data` `security/`: `BackupPasswordStore` + `KeystoreSecretWrapper` (alias `trening.backup.kek.v1`, `backup_pw.bin`), `PasswordRead`, `DbKeyEscrow` + `DbKeyEscrowStore` (`db_key_escrow.bin`, 87 B), `AtomicFiles` (shared atomic write, `DbKeyFileStore` now uses it), `MigrationCopies.deleteAll`. `prefs/AppPreferences.backedUpSnapshot()`.
- `:app` `feature/backup/`: `ExportBackupUseCase` (+ `BackupResult`, `BackupTrigger`, `BackupSessionAccess`, `BackupIoErrors`), `BackupStorage` / `SafBackupStorage` / `BackupDestination`, `ChangeBackupPasswordUseCase` (+ `DbKeyProvider`, `PasswordChangeResult`). `AppContainer` has `backupPasswordStore`, `dbKeyEscrowStore`, `backupStorage`, `exportBackup`, `changeBackupPassword`; `SessionContainer.backupReader()`; `BackupDependencies` exposes both use cases.

**Extension points for the next tickets.**
- T069 (schedule, settings UI, banners): call `app.exportBackup.export(destination?, BackupTrigger)` from the worker or the "Napravi backup sada" button; `BackupResult.Locked` already sets `backupDue`. In `FILE_BY_FILE` mode pass `BackupDestination.Document(uri)` from `ACTION_CREATE_DOCUMENT`. Failure reasons are in `BackupFailureReason` (`last_backup_attempt_reason`); show `permission_revoked` and `folder_unavailable` as "folder unavailable, choose it again". Password screen: two entries + "cannot be recovered" warning, then `app.changeBackupPassword.change(password, confirmation, BiometricAuthenticator(...), session.auditDao)`. T069 also owns the 14-day warning and the `backupDue` retry after unlock.
- T061 (restore): `BackupContainer.read(bytes, ...)` still reads from a byte array; use `readHeader` first. `AppPreferences.backedUpSnapshot()` keys are the DataStore key names (`reminder_plan_json` is a raw JSON string); apply them on restore. After restore, create a new escrow with `ChangeBackupPasswordUseCase` logic or `DbKeyEscrow.create` (new `dbKey`, D99).
- T070 (`KljucNevazi`): `DbKeyEscrow.open(escrowStore.read(), password)` gives the old `dbKey`; wrap it with a new KEK and reopen.
- T056 (delete all data): delete `backup_pw.bin`, `db_key_escrow.bin`, and the Keystore alias (`KeystoreSecretWrapper().delete()`).

**Decisions.** D177-backup (streaming export, verification, status) and D178-security (backup password, escrow, password change), both in `DECISIONS.md`.

**Deviations / notes.**
- Revoked permission is `permission_revoked`, a code separate from `folder_unavailable` (the ticket lists both reasons in the status; the UI should present them the same way). Both are covered by tests.
- Nothing is ever deleted, also not a file that failed verification (its name goes to the failure status). This follows F12.4 literally.
- The whole database snapshot is held in memory once while the export runs (not the file). With a year of data this is tens of MB.
- Found on the real SAF path (not visible in JVM tests): the device clock has sub-millisecond precision and the header stores milliseconds, so the verification compared different strings. `ExportBackupUseCase` truncates the start time to milliseconds (unit test added).
- Instrumented SAF test uses a local `DocumentsProvider` that lives in the **debug** source set (`app/src/debug`), protected by `MANAGE_DOCUMENTS`. It has to be in the app UID, because a provider in the test APK is a different UID and the system refuses access. The release manifest is untouched.
- Whether Google Drive's provider adds an extension to `application/octet-stream` names was not tested (no Drive on the emulator); T045/T069 on the phone.
- `KeystoreSecretWrapper` with `setUnlockedDeviceRequired(true)` was verified on the emulator with `unlockedDeviceRequired = false` (no screen lock, D127); the production flags are checked on the `KeyGenParameterSpec` (`KeystoreSecretWrapperSpecTest`).
- Room schema untouched (no `1.json` change).

**Follow-ups.** None blocking. T069 should also decide when to call `ChangeBackupPasswordUseCase` during onboarding (TECH 6.4).

**How to verify** (from `android/`): `./gradlew preCommit`. Key classes: `data` `BackupStreamingTest`, `BackupDatabaseReaderTest`, `DbKeyEscrowTest`, `BackupPasswordStoreTest`, `KeystoreSecretWrapperSpecTest`, `MigrationCopiesTest`; `app` `ExportBackupUseCaseTest`, `ChangeBackupPasswordUseCaseTest`, `BackupPasswordLogTest`. Instrumented (emulator lock): `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.trening.app.feature.backup.ExportBackupSafInstrumentedTest` (8 tests, passed on `Pixel_9_Pro_XL`); full `:app` and `:data` instrumented suites also ran green (3 and 1 skipped for missing PIN).
