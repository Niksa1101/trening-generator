# T008 — Backup container & crypto (.tgbak)

**Phase:** 02 — Foundations
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T001
**Covers:** TECH §7.1–7.2; DB §7.2 (payload); PRD F12.2, F12.6, F12.7 (version checks); D75, D87, D99

## What to build
Pure-JVM code in `:data` `backup/` that writes and reads `.tgbak` files exactly as D99 defines them:
- the binary container: `"TGBK"` | format | header length | header JSON (used as AAD) | ciphertext | GCM tag;
- the header model;
- Argon2id key derivation (Bouncy Castle `Argon2BytesGenerator`) and AES-256-GCM;
- gzip of the payload JSON;
- the payload model, with tables as lists of raw column maps;
- version checks;
- the dated file-name generator;
- the backup password policy.

## Context for the agent
- No Android or Room classes in this package. Tests must run as plain JVM tests (it may later also power a small desktop decrypt tool, TECH §7.2).
- Payload fields (D99): `format: "trening-backup"`, `format_version: 1`, `schema_version`, `app_version`, `engine_version`, `created_at`, `source_installation_id`, `preferences`, `tables`. `*_json` column values stay strings (byte-identical).
- Header (D99): `format`, `createdAt`, `appVersion`, `schemaVersion`, `engineVersion`, `kdf {alg, m, t, p, salt}`, `cipher {alg, nonce}`. No health data.
- Typed errors:
  - `WrongPasswordOrCorrupt`: the same error for a wrong password and a damaged file; never tell them apart;
  - `NewerFormat`, `NewerSchema`: checked from the header, before any decryption;
  - `HeaderMismatch`: header `schemaVersion` ≠ payload `schema_version`.
- Password policy (F12.6): at least 12 characters, NFC-normalized UTF-8, both entries equal. The password is never logged or stored by this package.
- File name: `trening-backup-YYYYMMDD-HHmm.tgbak` in a given `ZoneId`, with `-2`, `-3`… when the name exists. The function takes the set of existing names; reading and writing files is T053.
- Reading the database and SAF are T053 / T061, not this ticket.

## Acceptance criteria
- [x] Round trip: payload → bytes → payload is identical, including `*_json` strings byte for byte.
- [x] A wrong password and any flipped byte in the header, ciphertext or tag all give `WrongPasswordOrCorrupt`; header tampering is caught through the AAD.
- [x] `format > 1` → `NewerFormat`; `schemaVersion` > supported → `NewerSchema`; both are detected without decrypting the tables.
- [x] Header and payload schema version mismatch → `HeaderMismatch`.
- [x] Argon2id uses m = 64 MiB, t = 3, p = 1 with a 16-byte salt; each file gets a fresh 12-byte nonce and salt (two exports of the same payload differ).
- [x] The file-name generator handles the zone, collision suffixes, and never returns an existing name.
- [x] Password policy tests: minimum length, mismatch, NFC normalization.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-15, branch ticket/T008-backup-container

**Built** (`android/data/src/main/kotlin/dev/trening/data/backup/`, pure JVM, no Android/Room classes):
- `BackupContainer`: `write(payload, password, kdf = KdfParams.PRODUCTION, random = SecureRandom())`, `readHeader(bytes, supportedSchemaVersion)` (header preview without password), `read(bytes, password, supportedSchemaVersion)`. Layout `"TGBK" | u8 format | u16 BE headerLen | header JSON (AAD) | ciphertext | GCM tag`; payload is gzip JSON.
- `BackupHeader`, `BackupPayload` (+ `BackupRow = Map<String, JsonPrimitive>`), `BackupFormat`/`KdfParams`, `BackupException` (`WrongPasswordOrCorrupt`, `NewerFormat`, `NewerSchema`, `HeaderMismatch`), `BackupPasswordPolicy` (+ `PasswordCheck`), `BackupFileName.generate(now, zone, existing)`, internal `BackupCrypto` (Bouncy Castle `Argon2BytesGenerator`, JCA AES-256-GCM).
- No build file changes: `bcprov` and `kotlinx-serialization` were already declared in `:data`.

**Extension points:**
- T053 (export): build a `BackupPayload` (tables in DB 7.2 order, one key per table, raw values as `JsonPrimitive`/`JsonNull`, `*_json` as strings), call `BackupContainer.write`, name the file with `BackupFileName.generate(Instant, ZoneId, namesInFolder)`, validate passwords with `BackupPasswordPolicy.validate(p, confirmation)`. Pass the real clock/zone from the app layer. The package never reads a clock.
- T061 (restore): `readHeader` first for date/version preview (header is unauthenticated until `read`), then `read(bytes, password, ROOM_SCHEMA_VERSION)`. Number of cycles for the preview comes from the decrypted payload (`tables["cycle"]`), since the header holds no health data. Map `BackupException` subtypes to the Serbian messages.
- Production Argon2id takes roughly 0.3 s on a desktop JVM; call it off the main thread.

**Decisions:** D114-backup (container, errors, read bounds) and D115-backup (password and file name), both in `DECISIONS.md`.

**Deviations / notes:**
- Structural damage (bad magic, truncation, invalid JSON, bad base64) is also `WrongPasswordOrCorrupt` (no separate "not a backup" error).
- KDF params read from the header are limited to m 8p..256 MiB, t 1..16, p 1..8; otherwise corrupt (protects against OOM from a modified header). Decompressed payload capped at 256 MiB.
- A header altered to claim a newer schema/format gives `NewerSchema`/`NewerFormat` (checked before authentication, as required).
- File-name collision check is case-insensitive.

**Follow-ups:** none blocking. Streaming I/O (SAF) and the table order are T053/T061 concerns.

**How to verify** (from `android/`): `./gradlew :data:testDebugUnitTest` (40 tests) and `./gradlew preCommit` (green).
Test classes (`android/data/src/test/kotlin/dev/trening/data/backup/`): `BackupContainerTest` (round trip, byte-exact `*_json`, property test, wrong password, every-byte tamper, AAD header tamper, truncation, NewerFormat/NewerSchema without decrypting, HeaderMismatch, production KDF params, fresh salt/nonce, NFC, out-of-range KDF), `BackupCryptoTest` (Argon2id vectors cross-checked with argon2-cffi), `BackupFileNameTest`, `BackupPasswordPolicyTest`.
