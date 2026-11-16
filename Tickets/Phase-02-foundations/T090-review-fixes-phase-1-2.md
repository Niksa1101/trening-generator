# T090 — Review fixes for phases 1–2 (T001–T008)

**Phase:** 02 — Foundations
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T001, T002, T003, T004, T005, T006, T007, T008
**Covers:** code review of phases 1–2; D106, D108, D114, D118, D119, D120; PRD D5, F7.2; TECH §4.3, §2.5

## What to build
Fix what the review of T001–T008 found, before phase 3 builds on this code:
- `android/data/schemas/` in `.gitignore` until T043 (D106).
- `AppPreferences`: DataStore survives a corrupt file (`ReplaceFileCorruptionHandler`, `IOException` → defaults); `setBackupFolderUri` uses `setOrRemove`.
- `ConstraintSql.badDate`: also rejects impossible dates (`2026-02-31`, `2026-13-01`) via `date()`.
- Backup: lower the Argon2 memory limit (128 MiB), `OutOfMemoryError` → `WrongPasswordOrCorrupt`, decrypt without copying the whole body.
- Engine JSON: strict `EngineJson` for engine output and parity, lenient `EngineStorageJson` (`ignoreUnknownKeys`) for reading stored snapshots and backups.
- Sistem 13.2 aligned with PRD D5 (generator starts from L0/P0 without a reliable previous phase).
- Small items: `TemplateDefinition` KDoc, `fromCode`, `TgTheme` top-level values, `EngineHygieneTest` comment stripping and `HashMap`/`HashSet` ban, `requireNotNull` for signing properties, `Canonical.formatNumber` property test against `Double.toString`.
- Notes in later tickets (T012–T014, T019, T021, T032, T043, T053, T061) for what belongs to them.

## Context for the agent
- Nothing here changes behaviour that a finished ticket's acceptance criteria rely on; every change has a test or a ticket note.
- Never create, read or print the release keystore or its passwords (CLAUDE.md).
- Decisions: D121 (strict/lenient JSON), D122 (open items before the first push).

## Acceptance criteria
- [x] `android/data/schemas/` is ignored; ticket T043 has the "commit `1.json`" criterion.
- [x] `AppPreferences` returns defaults on `IOException` and corruption; other exceptions propagate; tested.
- [x] `badDate` rejects `2026-02-31` and `2026-13-01`, accepts `2024-02-29` and NULL; tested.
- [x] `KdfParams.MAX_M_KIB` is 128 MiB; a header above it is `WrongPasswordOrCorrupt` without deriving a key; `decrypt` takes offset and length.
- [x] `EngineStorageJson` reads unknown fields, `EngineJson` rejects them, both write the same JSON; tested.
- [x] Sistem 13.2 follows PRD D5; only that text changes.
- [x] Small items done; `formatNumber` digits equal `Double.toString` digits (or the fallback is implemented).
- [x] Later tickets carry the new criteria; Phases.md counts are 90 / phase 2 = 6.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T090-review-fixes

**Built:**
- `.gitignore`: `android/data/schemas/` (T043 removes it and commits `1.json`).
- `AppPreferences` (`:data` `prefs/`): `ReplaceFileCorruptionHandler`, private `data` flow that turns `IOException` into empty preferences (other exceptions propagate), `setBackupFolderUri` via `setOrRemove`. Tests in `AppPreferencesTest` (failing `DataStore`, propagation, folder removal).
- `ConstraintSql.badDate`: `date(NEW.c, '+0 days') IS NOT NEW.c` in addition to the GLOB. Tests in `DbConstraintsTest` (`2026-02-31`, `2026-02-29`, `2026-04-31`, `2026-13-01` abort; `2024-02-29` and NULL pass) and `ConstraintTest` (SQL text).
- Backup: `MAX_M_KIB` = 128 MiB, `OutOfMemoryError` → `WrongPasswordOrCorrupt` in `read`, `BackupCrypto.decrypt(key, nonce, aad, input, offset, length)` (no `copyOfRange` of the body). Tests: header with m = 129 MiB, boundary of `isReadable`.
- `:engine`: `EngineStorageJson` (D121) + `EngineJsonTest`; `fromCode` one-liner; `TemplateDefinition` KDoc; `EngineHygieneTest` strips comments by regex and bans `HashMap|hashMapOf|HashSet|hashSetOf`; `CanonicalTest` property test of `formatNumber` digits against `Double.toString` on JDK 21.
- `:core:designsystem`: `TgDarkColorScheme`, `TgTypographyDefault`, `TgShapesDefault`, `TgSpacingDefault` as top-level values used by `TgTheme`.
- `app/build.gradle.kts`: `requireNotNull` for the four signing properties; the message names the key only.
- Docs: Sistem 13.2 (PRD D5), D108 and D114 amended, D121 and D122 added, criteria added to T012, T013, T014, T019, T021, T032, T043, T053, T061.

**Decisions:** D121 (strict/lenient engine JSON), D122 (open items before the first push); D108 and D114 amended.

**Deviations from the plan:**
- `date(NEW.c) IS NOT NEW.c` does not work: plain `date()` returns `2026-02-31` unchanged in SQLite (it only returns NULL for impossible months). The `'+0 days'` modifier forces normalisation (`2026-03-03`), so the check uses it. Verified in Robolectric's SQLite and in SQLite 3.39.
- The `formatNumber` property test found no difference from `Double.toString` digits (for results with two or more digits; JDK writes at least two digits, so one-digit results are not compared). `shortestDigits` is unchanged and the T005 follow-up is closed.
- Ticket was created and claimed in one commit (new ticket, README 3.1 assumes an existing file).

**Follow-ups:** none new; items for later tickets are listed in their acceptance criteria (T012-T014, T019, T021, T032, T043, T053, T061).

**How to verify (from `android/`):**
- `./gradlew preCommit --rerun-tasks`
- `./gradlew :data:testDebugUnitTest --tests "*DbConstraintsTest" --tests "*AppPreferencesTest" --tests "*BackupContainerTest"`
- `./gradlew :engine:test --tests "*EngineHygieneTest" --tests "*Canonical*" --tests "*EngineJson*"`
- `./gradlew assembleDebug assembleRelease` (release still prints the unsigned warning without `keystore.properties`).
