# T090 — Review fixes for phases 1–2 (T001–T008)

**Phase:** 02 — Foundations
**Status:** in-progress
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
- [ ] `android/data/schemas/` is ignored; ticket T043 has the "commit `1.json`" criterion.
- [ ] `AppPreferences` returns defaults on `IOException` and corruption; other exceptions propagate; tested.
- [ ] `badDate` rejects `2026-02-31` and `2026-13-01`, accepts `2024-02-29` and NULL; tested.
- [ ] `KdfParams.MAX_M_KIB` is 128 MiB; a header above it is `WrongPasswordOrCorrupt` without deriving a key; `decrypt` takes offset and length.
- [ ] `EngineStorageJson` reads unknown fields, `EngineJson` rejects them, both write the same JSON; tested.
- [ ] Sistem 13.2 follows PRD D5; only that text changes.
- [ ] Small items done; `formatNumber` digits equal `Double.toString` digits (or the fallback is implemented).
- [ ] Later tickets carry the new criteria; Phases.md counts are 90 / phase 2 = 6.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T090-review-fixes
