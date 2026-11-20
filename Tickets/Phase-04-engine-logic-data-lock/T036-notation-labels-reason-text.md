# T036 — Notation, labels & reason text

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009, T016
**Covers:** PRD F4.4, F4.5, F22.2; TECH §9.6, §4.7, §3.3 (`lib/format/*`); D40, D70, D100

## What to build
`:app` `format/`, which turns engine output into Serbian text:
- **Notation**, ported from `web/src/lib/format/notation.ts`, e.g.:
  - `5 × 27`, `30 / 27 / 24 / 21 / 18`, `1…14…1`, "/n" per leg;
  - `3 × (4 + 5s TH + 3 + 5s TH + 2)`, `Krug 1–5: 9 / 8 / 8 / 7 / 6`;
  - "300s", "Do 90s", "min", `EMOM 40s × 15`, "5s po pon.", `RIR 2`, `2 × 12–20, 4 kg`.
- **Formula text** from `SetFormula`: `⌈60% × Z 45⌉ = 27`. When the base is a training max, the text says "TM" and never "% stvarnog maksimuma" (F4.4).
- **Labels**, ported from `labels.ts`, `elbow.ts`, `elbow-phases.ts`: band labels, substitution text (e.g. "umesto propadanja: P1 zadržaj na pola puta"), elbow phase names.
- **Dates** in `sr-Latn-RS`, e.g. "pon 16. nov".
- **`ReasonText`:** Serbian text with arguments for **every** `ReasonCode`, e.g. "Danas 2 serije manje zbog umora".

## Context for the agent
- Formatting only; never compute numbers in parallel with the engine (F21.3).
- New reason codes added later must get their text here (append-only, README §5).

## Acceptance criteria
- [x] The ported `web/tests/format` tests pass, including MAXXING notation (TH/BH, penalty, circular EMOM, pyramid).
- [x] A completeness test: every `ReasonCode` has a text, and every argument it uses is supplied.
- [x] TM formulas never say "% stvarnog maksimuma" (test).
- [x] Date format test ("pon 16. nov").
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T036-notation-labels-reason-text

**Built (`android/app/src/main/kotlin/dev/trening/app/format/`, package `dev.trening.app.format`):**
- `Notation.kt` (`Notation.scheme/itemDose/rest/restDetails/substitutionText/itemNote/blockHints/dayNotes/daySummary/blockTitle/penaltyLine`, `pctLabel`, `secLabel`), `Formula.kt` (`Formula.lines/maxSourceText`, `formulaText`, `MaxInfo`), `Labels.kt` (goal/template/week kind/day type/max source/schedule/block kind/exercise/test/base/region labels, `plural`), `MetaAccess.kt` (safe `BlockMeta` readers).
- `DateFormat.kt` ("pon 16. nov", `DateStyle`, `range`), `ElbowLabels.kt` (labels, `PainForm`), `ElbowPhaseText.kt` (L/P phase descriptions from engine tables), `History.kt`, `SettingsFormat.kt`.
- `ReasonText.kt` (`ReasonText.of(code, args)`, `of(Modification)`, `of(HorizonWarning)`, `specOf`) + `ReasonTexts.kt` (exhaustive `when` over all 87 `ReasonCode`s; a new code does not compile until it has text), `NextActionText.kt` (`ActionText(title, detail, cta)` for every `NextActionKind`, `RETEST_OR_EVALUATION` split by `args["mode"]`, banners), `PhaseProposalText.kt` (`reason(proposal, today)`, `phaseName`, `TestStatusText`).

**Extension points:** a ticket that adds a `ReasonCode` adds its branch at the end of the right group in `ReasonTexts.kt` (declare read arg keys via `spec(...)`); `ReasonTextTest` then checks it automatically (add sample values for any new arg key to `sample`). Screens call `Formula.lines(block, item, trainingMax = true)` when `baseValue` is a training max (engine does not mark it). T052/T054 use `Notation`, `Formula`; T059 uses `ReasonText`, `PhaseProposalText`; T060 uses `NextActionText`.

**Decisions:** D160-ui (texts in Kotlin, arg keys per reason, TM formula form, date tables, proposal text, labels).

**Deviations:**
- Dates use name tables instead of `DateTimeFormatter` + `sr-Latn-RS` (JDK vs ICU differ); TECH 9.6 says formatters.
- `PainMoment.TOKOM` label is "Tokom treninga" (TS had "Posle treninga").
- `setSquareLabel` stays in `:engine` (T025 allowed either).
- Code vs. blocker notes: no differences found. Ported tests: `web/tests/format/{notation,maxxing-notation,elbow-ui}.test.ts`; MAXXING blocks are real engine output (`expandBlocks` over the Zimski template, weeks 6-7) because `generateCycle` is still a stub (T068).

**Follow-ups:** T042, T040, T041, T049, T050 and any ticket adding reason codes: add text in `ReasonTexts.kt`. T052/T054/T059/T060 consume these helpers. No `strings_*.xml` entries were needed (text lives in `format/`).

**How to verify (from `android/`):** `./gradlew :app:testDebugUnitTest --tests 'dev.trening.app.format.*'` (`NotationTest`, `MaxxingNotationTest`, `ElbowAndHistoryFormatTest`, `ReasonTextTest`, `DateAndActionTextTest`, `TrainingMaxFormulaTest`), then `./gradlew preCommit`.
