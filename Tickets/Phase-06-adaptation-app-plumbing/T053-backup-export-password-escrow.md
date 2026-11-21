# T053 — Backup export, password store & escrow

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** in-progress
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
- [ ] Export from a fixture DB gives a payload with every table in order and raw values; `*_json` columns are byte-identical (test).
- [ ] A new dated name every time; an existing file is never overwritten.
- [ ] Verification failure → failure status with its reason; revoked folder permission → failure "folder unavailable".
- [ ] The escrow decrypts the `dbKey` with the password and fails with a wrong one.
- [ ] Instrumented on the emulator: export into a local SAF folder succeeds and verifies (emulator lock).
- [ ] The password never appears in logs (test over `Logx`).
- [ ] The export streams: write to the destination as a stream and do not keep the whole file in memory several times (review T090, D114).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T053-backup-export-password-escrow

_(filled in by the agent when done)_
