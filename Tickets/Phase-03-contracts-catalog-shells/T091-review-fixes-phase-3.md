# T091 — Review fixes for phase 3 (T009–T019)

**Phase:** 03 — Contracts, catalog & shells
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009, T010, T011, T012, T013, T014, T015, T016, T017, T018, T019
**Covers:** code review of phase 3; D105, D124–D136; PRD F20.3, F22.2; TECH §7.7; DB `plan_item`, `plan_adjustment`

## What to build
Fix what the review of T009–T019 found (8 important findings, about twenty small ones, no blockers), before phase 4 starts depending on these contracts:

**A. Engine contracts (T009)**
- `GeneratedItem` carries the v2 `plan_item` attributes (nullable, `null` = legacy default).
- `Modification` / `ItemRef` / `Dose` cover `plan_adjustment` (action, change source, set index, `loadG`, exercise, support height).
- Stub types use DB units (`observedLevel`, `loadG` + `supportHeightCm`).
- `RuleOverrides.of` drops keys equal to the base, so the stored hash is stable.
- `SpecializationRules` gets `progressionExposuresAtTop` and `exposuresPerWeekMax`.
- One ISO date codec (`model/LocalDateIso.kt`) used by calendar, facade and stamps.

**B. Engine port (T010–T015)**
- `cycleCalendar` vectors are owned by T068; message parity for `Bases` and `Rest`; `jsNumberToString`; `isMeasured`; Letnji `weeks by lazy` like Beast/Zimski; Letnji `heavyGrip` decision; `ZIMSKI_WEEKS_BEZ_AZ` reference; schedule tests (Beast week 4+, omitted list).

**C. App and design system (T016–T018)**
- No deep links into the nav graph (intent extras and data are stripped); `AppNavigator.back()` never pops the last destination.
- Notification channels without `lockscreenVisibility`; builder helper with a public version without health data.
- `data_extraction_rules.xml` covers all device-transfer domains.
- Bottom bar never smaller than the normal label size; `TgSetSquare` state text and shape-based active marker; `TgTimerDisplay` repeated announcements; real `fontScale` 2.0 in all T018 tests (also in dialog and sheet windows).

**D. Data and security (T019)**
- `DbOpenFailure`: `SchemaMismatch`, `KeystoreUnavailable`, `KeyFileWriteFailed` (none offers "start from zero"); `db_key.bin` durability; a hygiene test against re-opening connections after the key is deleted.

**E. Documents and tickets**
- New decisions, amendments to D124–D136, DB.md corrections, criteria for T034, T044, T045, T050, T061, T068, T070, T073, T084, Kover per package.

## Context for the agent
- Same shape as T090: nothing here changes behaviour that a finished ticket's acceptance criteria rely on, except where a criterion was wrong (these are listed in the completion notes).
- Never create, read or print the release keystore or its passwords (CLAUDE.md).
- The detailed plan is the user's message that created this ticket; every finding has its own row in the completion notes.

## Acceptance criteria
- [ ] A1–A6: engine contracts cover `plan_item` and `plan_adjustment`; override hash round-trips; one ISO codec; tested.
- [ ] B1–B7: parity messages, `isMeasured`, Letnji laziness and `assertSame`, schedule tests; T068 owns the `cycleCalendar` vectors.
- [ ] C1–C8: no deep links, `back()` safe, notification helper, backup rules, bottom bar, set squares, timer events, real `fontScale` 2.0; tested.
- [ ] D1–D3: new open failures, key file durability, hygiene test; tested (JVM and instrumented).
- [ ] E: decisions D?? added, D124–D136 amended, DB.md fixed, later tickets carry the new criteria.
- [ ] Kover per package rule added or moved to T073 with a decision.
- [ ] Phases.md counts are 91 / 87 agent tickets / phase 3 = 12.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T091-review-fixes-phase-3
