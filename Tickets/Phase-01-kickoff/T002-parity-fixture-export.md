# T002 — Parity & golden fixture export from the frozen TS engine

**Phase:** 01 — Kickoff
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** None — can start immediately
**Covers:** TECH §10.2–10.3, §4.2; PRD AT24, AT25; D72, D85, D107

## What to build
A script `web/scripts/export-parity-fixtures.ts` that runs the frozen TS engine 1.1.0 and writes deterministic JSON fixtures into `android/engine/src/test/resources/`. Every Kotlin port ticket checks its output against these files. The generated fixtures are committed.

## Context for the agent
- CLAUDE.md: `web/` is frozen; this script is the only allowed change there. Don't change engine code, tests or dependencies in `web/`. Run it with the runner the project already has (`pnpm tsx scripts/export-parity-fixtures.ts --out ../android/engine/src/test/resources`). Create the output folders if `android/` doesn't exist yet.
- TECH §10.3 outputs:
  - `parity/cycle-*.json` (`{ name, input, inputsHash, output }`) for the matrix: 3 templates × elbow off/on × start phases (L0/P0, L2/P1, L4/P4) × schedules (default, 2 upper, 4 upper, omitted day) × maxes (golden, small 0–5, large);
  - `parity/recompute-*.json` (with phase history) and `parity/testweek-*.json`;
  - `parity/units.json` (`reps`, `descendingFromBottom`, `pyramidPeakByVolume`, `peakBySumPct`, `scaleSets/scalePeak`, `defaultRest`, `proposePhase`);
  - `parity/canonical.json` (`canonicalJson` + SHA-256 vectors: č/ć/š/ž/đ, emoji, `0.1`, `1e21`, `-0`, nested objects);
  - `golden/{letnji,beast,zimski}.json` from `web/tests/engine/fixtures`, with exception lists (Sistem 11, D19/D23/D24/D69);
  - `manifest.json`.
- **Extra per-module dumps (D107)**, so each port ticket can be checked on its own:
  - `parity/catalog.json`: exercise catalog;
  - `parity/templates/<template>.json`: each template spec, serialized as in TS (Letnji, Beast, Zimski MAXXING, deload, test week);
  - `parity/blocks.json`: `expandBlock` input/output vectors, at least 2 per `BlockKind`, with and without modifiers (incl. `th_bh`, `penalty`, `kruzni`, `jr`, `ladder`, pyramids, `emom`, `kompleks`, `active_rest`, `abs`, `hiit`);
  - `parity/schedule.json`: `mapWeek` / `validateSchedule` vectors (default 5 days, 2 and 4 upper, omitted day, elbow mode, pre-heavy cap, de-heavy, invalid schedules with error codes);
  - `parity/bases.json`: `resolveMaxes` incl. derived values, band, minimums;
  - `parity/abs-hiit.json`: library and generated blocks per level and template;
  - `parity/elbow.json`: L0–L4/P0–P4 tables, substitutions, modifier vectors, projection, `proposePhase` cases.
- Output must be deterministic: stable key order, every case has a `name`, no wall-clock timestamps anywhere. Numbers exactly as `JSON.stringify` writes them.
- Don't read or copy anything from `Podaci/` (CLAUDE.md).

## Acceptance criteria
- [ ] One command from `web/` regenerates every file; a second run gives byte-identical output (`git diff` empty).
- [ ] `manifest.json` lists TS engine version 1.1.0, the git commit, the number of cases per file and the SHA-256 of every file.
- [ ] The cycle matrix covers every combination above; impossible combinations are skipped with a reason listed in the manifest.
- [ ] Golden fixtures for Letnji, Beast and Zimski (36 days incl. 12 MAXXING) are exported with their exception lists.
- [ ] All D107 per-module dumps are present.
- [ ] Nothing else in `web/` changed, and the web engine tests still pass.
- [ ] Definition of done (README §4); for this `web/`-only ticket, the checks are the two above instead of `preCommit`.

## Completion notes
Claimed 2026-11-15, branch ticket/T002-parity-fixture-export

_(rest filled in by the agent when done)_
