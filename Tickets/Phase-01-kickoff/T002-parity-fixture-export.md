# T002 — Parity & golden fixture export from the frozen TS engine

**Phase:** 01 — Kickoff
**Status:** done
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
- [x] One command from `web/` regenerates every file; a second run gives byte-identical output (`git diff` empty).
- [x] `manifest.json` lists TS engine version 1.1.0, the git commit, the number of cases per file and the SHA-256 of every file.
- [x] The cycle matrix covers every combination above; impossible combinations are skipped with a reason listed in the manifest.
- [x] Golden fixtures for Letnji, Beast and Zimski (36 days incl. 12 MAXXING) are exported with their exception lists.
- [x] All D107 per-module dumps are present.
- [x] Nothing else in `web/` changed, and the web engine tests still pass.
- [x] Definition of done (README §4); for this `web/`-only ticket, the checks are the two above instead of `preCommit`.

## Completion notes
Claimed 2026-11-15, branch ticket/T002-parity-fixture-export

**Built**
- `web/scripts/export-parity-fixtures.ts` (the only `web/` change). Run from `web/`: `pnpm tsx scripts/export-parity-fixtures.ts --out ../android/engine/src/test/resources`. Output is committed under `android/engine/src/test/resources/`: 188 files, 13,565 cases, about 27 MB (cycle matrix is about 19 MB of it, compact JSON).
- `manifest.json`: TS engine 1.1.0, `tsEngineCommit` (last commit that touched `web/src/lib/engine` or `web/tests/engine/fixtures`, not `HEAD`, so committing fixtures does not change the manifest), cases and SHA-256 per file, `skipped` (27, each with a reason) and `engineErrors` (cases where the TS engine throws; they are fixtures too). It does not list its own hash.
- `parity/cycle-*.json` (138 files): the full matrix 3 templates x {normal, elbow L0P0 / L2P1 / L4P4} x schedules `default`, `two_upper`, `four_upper`, `omitted_day` x maxes `golden`, `small`, `large`, plus 21 `cycle-extra-*` cases. `parity/recompute-*.json` (13, with phase history), `parity/testweek-*.json` (20). Shape: `{ name, input, inputsHash, inputsHashPreimage, output }`; a case the engine rejects has `output: null` and `error: { type, code, message }`. Compare `type` and `code` only.
- `parity/units.json` (reps, descendingFromBottom, pyramidPeakByVolume, peakBySumPct, scaleSets, scalePeak, defaultRest, proposePhase, plus pyramids, ladder, rest helpers, calendar), `parity/canonical.json` (JCS + SHA-256 vectors; `inputJson` is raw JSON text so `-0` and `1e21` arrive exactly), `golden/{letnji,beast,zimski}.json` (`data`, `expected`, `exceptions`; 36 / 40 / 36 days, Zimski has 12 MAXXING days).
- D107 dumps: `parity/catalog.json`, `parity/templates/{letnji,beast,zimski,deload,test-week,registry}.json`, `parity/blocks.json` (8 modifier variants for each spec, at least 2 specs for every one of the 22 `BlockKind`s, checked by the script), `parity/schedule.json` (validateSchedule, slotOrder, deHeavy, emomOnlyDay, enforceMinEmom, slot caps, mapWeek), `parity/bases.json`, `parity/abs-hiit.json`, `parity/elbow.json` (L/P tables, substitutions, prohibitions, modifiers, projection, policy, pain rule, 37 `proposePhase` cases).
- Every vector file uses `{ name, input, output | error }`. Functions that take hooks (`expandBlock`) get a serializable `ModDesc` (`none`, `slot`, `elbow`, `compose`) that the Kotlin test maps to `slotModifiers`, `elbowBlockModifiers`, `composeModifiers`; maxes are referenced by name from `maxSets` in the same file.

**Extension points for the port tickets**
- Read `parity/templates/*.json` for template specs, `parity/blocks.json` for T-block tickets, `parity/schedule.json` for the schedule port, `parity/elbow.json` for the elbow port, `parity/cycle-*.json` / `recompute-*` / `testweek-*` for the legacy generator, `golden/*.json` for AT24/AT25.
- Regenerate only if the frozen TS engine or its fixtures change on purpose (TECH §10.3); the script checks that the golden `expected` equals data plus exceptions, so it refuses to export a failing fixture.

**Decisions:** D109 (fixture format, error cases, skipped combinations, manifest commit).

**Deviations**
- Elbow x `four_upper` is skipped (27 combinations): four upper days always include two in a row and `validateSchedule` rejects them. Listed in the manifest with the reason.
- Engine errors are exported as `error` fixtures (not skipped), since Kotlin must throw the same codes.
- In a worktree `pnpm tsx` tries to run `install` when `node_modules` is a junction, so I used `web/node_modules/.bin/tsx` directly. On the main checkout `pnpm tsx ...` is the documented command.

**Follow-ups**
- Kotlin side: `LegacyParityTest` must compare numbers numerically and `null` = absent (TECH §10.3). Fixture JSON never contains `-0`; `canonical.json` has it in `inputJson` text only.
- Repo size: the fixtures are about 27 MB of text. If that becomes a problem, drop `large` or `small` from the cycle matrix in the script and regenerate (decision needed first).

**How to verify**
- `cd web && pnpm tsx scripts/export-parity-fixtures.ts --out ../android/engine/src/test/resources` then `git diff --stat` is empty (byte-identical second run).
- `cd web && pnpm vitest run --project unit` (751 tests passed), `pnpm tsc --noEmit` and `eslint scripts/export-parity-fixtures.ts` are clean.
