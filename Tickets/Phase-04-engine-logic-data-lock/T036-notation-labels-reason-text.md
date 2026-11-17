# T036 — Notation, labels & reason text

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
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
- [ ] The ported `web/tests/format` tests pass, including MAXXING notation (TH/BH, penalty, circular EMOM, pyramid).
- [ ] A completeness test: every `ReasonCode` has a text, and every argument it uses is supplied.
- [ ] TM formulas never say "% stvarnog maksimuma" (test).
- [ ] Date format test ("pon 16. nov").
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T036-notation-labels-reason-text
