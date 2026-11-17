# T019 — Keystore key manager & SQLCipher opening

**Phase:** 03 — Contracts, catalog & shells
**Status:** done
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
- [x] Instrumented:
  - the DB opens with the key, and the file doesn't start with `SQLite format 3`;
  - a wrong key gives `WrongKey`;
  - `rekey` works;
  - `KeyInfo` shows user-auth required, not invalidated by biometric enrollment, unlocked device required. (Spec test covers all flags; the real-key `KeyInfo` test is skipped on the AVD, which has no screen lock. See notes.)
- [x] Deleting the Keystore alias gives `KeyInvalidated` without a crash (instrumented).
- [x] JVM tests: the `db_key.bin` file format, the error mapping, and the key-wipe helper.
- [x] `foreign_keys` and `secure_delete` are set through the SQLCipher hook (`postKey`) or `onConfigure`, not only in `onOpen`; an instrumented test checks both PRAGMAs on the connection that writes and on the connection that reads (review T090).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T019-keystore-sqlcipher

**Built (`android/data/src/main/kotlin/dev/trening/data/security/`):**
- `KeyManager` + `KekPolicy`: `generateDbKey()` (SecureRandom 32 B), `createKek()` (alias `trening.db.kek.v1`, AES-256-GCM, auth on every use with `BIOMETRIC_STRONG or DEVICE_CREDENTIAL`, unlocked device, `setInvalidatedByBiometricEnrollment(false)`, StrongBox then TEE), `encryptCipher()` / `wrap(cipher, dbKey)`, `decryptCipher()` / `unwrap(cipher)`, `kekInfo()`, `deleteKek()`, `deleteKeyFile()`. `KeyManager.production(context)` uses `noBackupFilesDir/keys/db_key.bin`. `kekSpec(policy, strongBox)` is public for tests.
- `DbKeyFile` / `DbKeyFileStore`: `db_key.bin` v1 format (66 B, magic `TGDK`, GCM AAD `trening.db.key.v1`) with atomic write.
- `DatabaseOpener`: `open(dbKey)` opens `TreningDatabase` through `CipherOpenHelperFactory(SupportOpenHelperFactory(x'<hex>'))` with journal `TRUNCATE`, runs `quick_check`, and wipes the key and the passphrase. `rekey(oldKey, newKey)` works on the closed file. Also `databaseFile`, `databaseExists()`, `loadSqlCipher()`.
- `SecurePragmasHook` (`postKey`: `foreign_keys`, `secure_delete` on every connection) and `CipherOpenHelperFactory` (`onConfigure` → `setForeignKeyConstraintsEnabled(true)`; `onCorruption` never deletes the file).
- `DbOpenFailure` (`KeyInvalidated`, `KeyFileMissing`, `KeyFileCorrupt`, `WrongKey`, `DatabaseCorrupt`, plus `NotAuthenticated` with `needsRecovery = false`), `OpenResult<T>`, `DbOpenFailures.fromKeystore/fromDatabase`.
- `KeyWipe.kt`: `ByteArray.wipe()`, `CharArray.wipe()`, `useAndWipe {}`, `isWiped()`. `SqlCipherKey.passphrase(dbKey)` builds the raw-key bytes without a `String`.

**Extension points:**
- T034 (lock flow): first start = `createKek()` → `encryptCipher()` → `BiometricPrompt(CryptoObject(cipher))` → `wrap(authCipher, dbKey)` → `DatabaseOpener.open(dbKey)`. Unlock = `decryptCipher()` → prompt → `unwrap(authCipher)` → `open(key)`. Check `KeyguardManager.isDeviceSecure` before `createKek()` (TECH 6.2). `NotAuthenticated` means "try again", not recovery.
- T070 (`KljucNevazi`): show it for every `Failure` with `needsRecovery == true`. The DB file is never deleted by this code.
- T053 (escrow): put `db_key_escrow.bin` next to `db_key.bin` (`KeyManager.keyFile(context).parentFile`). Use `useAndWipe` for keys.
- T061 (restore): crash-safe order (D127): wrap the new key into `db_key.bin.new` (`createKek()`/`encryptCipher()`/`wrap(new)`), then swap the DB or `DatabaseOpener.rekey(old, new)` on a closed DB, then atomically rename `.new` to `db_key.bin`.
- T043: the SQLCipher JSON check can reuse `DatabaseOpener` with a test name and key.

**Decisions:** `D127-security: db_key.bin, test alias i greške otvaranja (T019)` and `D128-data: SQLCipher sa jednom konekcijom, PRAGMA preko hook-a i rekey (T019)`.

**Deviations / notes:**
- **KeyInfo on the AVD:** a key that needs user auth can only be made on a device with a screen lock. `Pixel_9_Pro_XL` has none (`locksettings get-disabled` = true), so `KeyManagerTest.produkcijskiKljucKeyInfo` is skipped there (`assumeTrue(isDeviceSecure)`). I did not change the emulator's security settings. The flags are checked on `KeyGenParameterSpec` (`produkcijskiSpecImaZastaviceIzTech63`, which also covers `unlockedDeviceRequired`, since `KeyInfo` has no getter for it). To run the real-key check, run `connectedDebugAndroidTest` on a device with a PIN, such as the phone in T045 or an emulator where the user set a PIN.
- One connection (no WAL) so the key can really be wiped. With WAL, SQLCipher would need the passphrase for every new reader connection. The "writer and reader connection" test therefore checks the Room connection from two threads, plus a separate read-only SQLCipher connection opened with the same hook.
- `DbOpenFailure.NotAuthenticated` is a sixth type beyond the ticket's five.
- `TreningDatabase.builder()` is unchanged; `DatabaseOpener` adds `openHelperFactory` and the journal mode.

**Follow-ups:**
- T034/T045: run `KeyManagerTest.produkcijskiKljucKeyInfo` on a device with a screen lock.
- T034: wire `DatabaseOpener` into `SessionContainer` creation and close the DB on lock.
- T043: the instrumented SQLCipher JSON check (D117).

**How to verify (from `android/`):**
- `./gradlew preCommit` is green.
- JVM: `./gradlew :data:testDebugUnitTest --tests "dev.trening.data.security.*"`. `DbKeyFileTest` (6) checks the format and the store, `KeyWipeTest` (6) checks wiping and the passphrase, and `DbOpenFailuresTest` (3, Robolectric) checks the mapping.
- Instrumented (emulator lock, README §7): `./gradlew :data:connectedDebugAndroidTest`. `DatabaseOpenerTest` (7) covers open with the key, the file not being plain SQLite, the key being wiped, `WrongKey` with the file kept, `rekey`, rekey with the wrong old key, a corrupt page giving `DatabaseCorrupt`, the PRAGMAs on writer, reader and read-only connections, and the full KeyManager→DB flow plus a deleted alias giving `KeyInvalidated`. `KeyManagerTest` (7) covers wrap/unwrap, a deleted alias, a replaced KEK, a missing or corrupt file, a tampered ciphertext, the spec flags and KeyInfo. Result on `Pixel_9_Pro_XL` (API 37): 14 passed, 1 skipped (KeyInfo, no screen lock).
