# T008 — Backup container & crypto (.tgbak)

**Phase:** 02 — Foundations
**Status:** in-progress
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
- [ ] Round trip: payload → bytes → payload is identical, including `*_json` strings byte for byte.
- [ ] A wrong password and any flipped byte in the header, ciphertext or tag all give `WrongPasswordOrCorrupt`; header tampering is caught through the AAD.
- [ ] `format > 1` → `NewerFormat`; `schemaVersion` > supported → `NewerSchema`; both are detected without decrypting the tables.
- [ ] Header and payload schema version mismatch → `HeaderMismatch`.
- [ ] Argon2id uses m = 64 MiB, t = 3, p = 1 with a 16-byte salt; each file gets a fresh 12-byte nonce and salt (two exports of the same payload differ).
- [ ] The file-name generator handles the zone, collision suffixes, and never returns an existing name.
- [ ] Password policy tests: minimum length, mismatch, NFC normalization.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-15, branch ticket/T008-backup-container

_(filled in by the agent when done)_
