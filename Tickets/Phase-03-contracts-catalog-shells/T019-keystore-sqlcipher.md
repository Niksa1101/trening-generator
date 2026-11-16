# T019 — Keystore key manager & SQLCipher opening

**Phase:** 03 — Contracts, catalog & shells
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T006
**Covers:** TECH §6.3, §6.4 (failure detection), §10.6 (instrumented); DB §1.7; PRD F1.3, §9; D73, D86

## What to build
`:data` `security/`, which keeps the database key safe and opens the encrypted database:
- **`KeyManager`:**
  - generates a 32-byte `dbKey` with `SecureRandom`;
  - creates Keystore alias `trening.db.kek.v1` (AES-256-GCM) with exactly the TECH §6.3 parameters: user authentication on every use (`BIOMETRIC_STRONG or DEVICE_CREDENTIAL`), unlocked device required, `setInvalidatedByBiometricEnrollment(false)`, StrongBox with TEE fallback;
  - wraps and unwraps the key through `Cipher` objects that T034 passes to `BiometricPrompt` as a `CryptoObject`;
  - stores `{iv, ciphertext}` in `noBackupFilesDir/keys/db_key.bin`.
- **`DatabaseOpener`:**
  - opens `TreningDatabase` with SQLCipher using the raw key (`x'<64 hex>'`, no PBKDF2) through `SupportOpenHelperFactory`;
  - wipes the key bytes right after opening;
  - supports `PRAGMA rekey`.
- **Typed open failures** for T070: `KeyInvalidated`, `KeyFileMissing`, `KeyFileCorrupt`, `WrongKey`, `DatabaseCorrupt`. These are never crashes.

## Context for the agent
- The `BiometricPrompt` UI is T034. Here, expose "init cipher for encrypt/decrypt" and "complete with authenticated cipher".
- SQLCipher is native and doesn't run in Robolectric, so the key checks are instrumented tests on the emulator (emulator lock, README §7). Auth-bound Keystore operations may need a test-only alias without the auth requirement to open SQLCipher in tests; assert the production key's flags through `KeyInfo`.
- Escrow (a password-wrapped copy of the key) is T053; restore key rotation is T061.

## Acceptance criteria
- [ ] Instrumented:
  - the DB opens with the key, and the file doesn't start with `SQLite format 3`;
  - a wrong key gives `WrongKey`;
  - `rekey` works;
  - `KeyInfo` shows user-auth required, not invalidated by biometric enrollment, unlocked device required.
- [ ] Deleting the Keystore alias gives `KeyInvalidated` without a crash (instrumented).
- [ ] JVM tests: the `db_key.bin` file format, the error mapping, and the key-wipe helper.
- [ ] `foreign_keys` and `secure_delete` are set through the SQLCipher hook (`postKey`) or `onConfigure`, not only in `onOpen`; an instrumented test checks both PRAGMAs on the connection that writes and on the connection that reads (review T090).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T019-keystore-sqlcipher

_(filled in by the agent when done)_
