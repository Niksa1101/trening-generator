# T091 — Review fixes for phase 3 (T009–T019)

**Phase:** 03 — Contracts, catalog & shells
**Status:** done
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
- [x] A1–A6: engine contracts cover `plan_item` and `plan_adjustment`; override hash round-trips; one ISO codec; tested.
- [x] B1–B7: parity messages, `isMeasured`, Letnji laziness and `assertSame`, schedule tests; T068 owns the `cycleCalendar` vectors.
- [x] C1–C8: no deep links, `back()` safe, notification helper, backup rules, bottom bar, set squares, timer events, real `fontScale` 2.0; tested.
- [x] D1–D3: new open failures, key file durability, hygiene test; tested (JVM and instrumented).
- [x] E: decisions D137–D141 added, D124–D136 amended, DB.md fixed, later tickets carry the new criteria.
- [x] Kover per package rule added or moved to T073 with a decision.
- [x] Phases.md counts are 91 / 87 agent tickets / phase 3 = 12.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T091-review-fixes-phase-3

**Built (every item of the review has a row):**

| Review item | Done |
|---|---|
| Important 1: deep links | C1: `MainActivity` strips extras and data in `onCreate` and `onNewIntent`; `MainActivityDeepLinkTest` (id taken from the real graph) opens Danas. D139. |
| Important 2: `back()` | C2: `previousBackStackEntry != null && popBackStack()`; 3 tests in `AppNavigationTest`. |
| Important 3: v2 item attributes | A1: 10 nullable fields in `GeneratedItem`; legacy JSON unchanged. D138. |
| Important 4: `Modification` ↔ `plan_adjustment` | A2: `action`, `changeSource`, `setIndex`, `Dose.loadG` + `exercise` + `supportHeightCm`; DB.md `before_json` has `supportHeightCm`. D138. |
| Important 5: `cycleCalendar` vectors | B1: comment fixed; T068 owns the 13 vectors (criterion added); D124 and T010 notes corrected. |
| Important 6: real `fontScale` 2.0 | C8: all T018 tests on `CORE_QUALIFIERS` + NATIVE + `SystemFontScaleRule`; `OverlaysTestSupport.kt` deleted; `assertCoreNoClipping` takes several roots. D135/D136. |
| Important 7: open failures | D1: `SchemaMismatch`, `KeystoreUnavailable`, `KeyFileWriteFailed` (+ `KeyFileReadFailed`); unit and instrumented tests. D127/D140. T034, T061, T070 carry criteria. |
| Important 8: docs and owners | E: D137–D141 and amendments of D124–D128, D130–D132, D134–D136; DB.md rows 115, 396; T009 notes 76 → 75; T019 T061 order. |
| Small: stub units | A3: `observedLevel`, `loadG` + `supportHeightCm`. |
| Small: `RuleOverrides.of` | A4: drops base-equal keys; hash round-trip tests in `EngineStampsTest`. |
| Small: `RuleConfig` | A5: `progressionExposuresAtTop = 2`, `exposuresPerWeekMax = 3`; new `V1_HASH` `da0f4984…7e81`; T050 uses them. |
| Small: ISO codec | A6: `model/LocalDateIso.kt` for JSON, calendar, facade and stamps; strict like TS. |
| Small: parity messages | B2: en dash in `Bases`, `jsNumberToString` (`canonical/JsNumber.kt`) in `Rest` and `Formula`, `≥` in `Formula` messages; parity tests compare `message`. |
| Small: `isDerived` | B3: KDoc fixed, `isMeasured` added, test. |
| Small: Letnji | B4: `weeks` and `weeksWithoutAZ` are `by lazy`, `assertSame` + `firstDifference`; B5: `heavyGrip` decision D137. |
| Small: Zimski ref | B6: `withoutAZ(ZIMSKI_WEEKS)` in code comment and D134. |
| Small: schedule tests | B7: Beast week 4+ test, name-based `slotOrder bez upper dana`, `omitted.isEmpty()`. |
| Small: notifications | C3: `lockscreenVisibility` removed; `privateWithPublicVersion(context, channelId, smallIcon, publicTitle)` + test; T044 and T084 criteria. |
| Small: extraction rules | C4: four `device_*` domains in both sections; `ManifestHardeningTest` extended. |
| Small: bottom bar | C5: minimum label size is the size at `fontScale` 1.0; test reads the real size from `TextLayoutResult`. |
| Small: set squares | C6: bold number + bar for the active square; `TgSetSquareGroup(title, states, ...)` shows "Urađeno N od M · sada serija K". |
| Small: timer announcements | C7: `TgTimerEvent(text, sequence)`; the row blanks for one frame when only `sequence` changes. |
| Small: key file | D2: best-effort directory `fsync`, `.tmp` deleted on failure. D3: `DataHygieneTest`, KDoc, D128. |
| Small: Kover per package | New rule `groupBy = PACKAGE`, ≥ 90% (all packages pass; lowest `state` 90.5%); D141, T073 criterion. |
| Small: T045 | Criterion: `KeyManagerTest.produkcijskiKljucKeyInfo` must pass on the phone with a PIN. |

**Decisions:** D137 (Letnji `heavyGrip`), D138 (v2 item, `Modification`, units, ISO codec, messages), D139 (no deep links, `back()`), D140 (open failures and key durability), D141 (Kover per package). Amended: D124, D125, D126, D127, D128, D130, D131, D132, D133, D134, D135, D136.

**Deviations from the plan:**
- C1: the test uses `Robolectric.buildActivity` + `createEmptyComposeRule`; `ActivityScenario.launch` blocks forever with that Intent.
- C3: the helper takes `context`, `channelId` and `smallIcon` as well (the public version needs them). The app has no small-icon drawable yet; T044 adds it.
- C6: `TgSetSquareGroup` has a new required `states` parameter (breaking, gallery updated).
- C8: font scale comes from a `SystemFontScaleRule` (`RuntimeEnvironment.setFontScale`), not an `@After`. Typed-confirmation tests moved to `TgConfirmDialogTypedTest` in legacy mode: in Robolectric NATIVE a text field inside a `Dialog` never goes idle (D135).
- D1: added `KeyFileReadFailed` (an `IOException` when reading `db_key.bin` would otherwise end as "Počni od nule").
- B2: `Formula` messages also use `≥` like the TS fixture (found while adding the message comparison).
- A4: `merge` now works on differences from the base (documented in KDoc, tested; v1 has no default overrides).
- The manual deep-link check on the emulator used a made-up destination id (the real `KljucNevazi` id is covered by `MainActivityDeepLinkTest`): the debug app opened Danas ("Danas / Plan / Napredak / Podešavanja" tabs, no crash, no route from the Intent). `FLAG_SECURE` makes screenshots black, so the screen was read with `uiautomator`.
- Subagent leftovers (a hung Robolectric worker and its gradlew client) locked `core/designsystem/build`; they were stopped with the user's permission and everything was re-run from scratch.

**Follow-ups:** T034 handles the four new failure types; T044 adds the small icon; T061 uses the crash-safe key order; T068 drops the `cycleCalendar` filter; T073 keeps the per-package Kover rule green. `TgSetSquareGroup` says "sada serija N" for every group kind (ladder and TH/BH parts read slightly off): wording belongs to T054.

**How to verify (from `android/`):**
- `./gradlew preCommit --rerun-tasks` (green, 1 m 52 s)
- `./gradlew :data:connectedDebugAndroidTest` on `Pixel_9_Pro_XL` (16 passed, 1 skipped: `KeyInfo`, the AVD has no screen lock)
- `./gradlew assembleDebug assembleRelease` (release stays unsigned without `keystore.properties`)
