# T004 — Engine core: model types, block contracts, formula & template helpers

**Phase:** 02 — Foundations
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T001, T002
**Covers:** TECH §4.1–4.3, §4.2 (types, errors, formula, version, templates common/helpers/index); Sistem 1, 4D; D85, D100, D105

## What to build
The base of `:engine`, which every other engine ticket builds on:
- `model/`: the TS model from `web/src/lib/engine/types.ts` (codes, specs, generated output) and `EngineException`;
- `formula/`: `Formula` and `JsMath` (`jsRound`, `ceilSafe`, `normalize`, descending sets, pyramids and ladders, `peakBySumPct`, myo);
- shared JSON configuration;
- template `common` and `helpers`;
- the template registry with one placeholder object per template;
- shared block types.

## Context for the agent
- Port rules are in TECH §4.3; follow them literally:
  - sealed interfaces with a `"kind"` discriminator; `@SerialName` = TS codes; optional = `T? = null` with `explicitNulls = false`;
  - `Int` for reps, sets and seconds, `Double` for percentages;
  - `jsRound = floor(x + 0.5)`; never `kotlin.math.round`;
  - keep the order of float operations; stable sorts; no `HashMap` iteration.
- **All v1 enums** from `types.ts` (DB §2.1 codes) live in `model/` (D100). v2 enums come in T009.
- **Shared block contracts (D105):** `BlockModifiers`, `IDENTITY_MODIFIERS`, `PctQuery` and `ExpandContext` move into `model/` here. Schedule, elbow and ABS/HIIT import only these types, so they can be ported before blocks (T020). The implementations stay in T020/T037.
- **Template registry (D105):** `Templates` maps each `TemplateId`/version (`letnji_v1`, `beast_v1`, `zimski_maxxing_v2`, deload, test week) to an object declared in its own file as a placeholder. T012–T014 and T021 fill those files without editing the registry. `zimski_design_v1` is not ported (D83).
- `EngineVersion` is already there from T001. Keep it.
- Verification uses the fixtures from T002. T005 (the comparison harness) runs in parallel, so write a small null-stripping JSON comparison helper in your own tests.

## Acceptance criteria
- [ ] Every `input` and `output` in `parity/cycle-*.json`, `recompute-*.json` and `testweek-*.json` deserializes into the Kotlin model and serializes back to an equal JSON tree (nulls ≡ absent).
- [ ] Formula functions match every `units.json` vector (`reps`, `descendingFromBottom`, `pyramidPeakByVolume`, `peakBySumPct`, `scaleSets`/`scalePeak`) and the Sistem examples in TECH §10.2:
  - Z 45 → 27 / 32 / 41;
  - S 86 → 35 / 18;
  - S 58 → 30 / 27 / 24 / 21 / 18;
  - Z 43 at 3.5×MAX → peak 17.
- [ ] `jsRound` matches JS `Math.round` for negative and `.5` inputs; `kotlin.math.round` appears nowhere in `:engine` (checked with grep; noted in completion notes).
- [ ] Template helpers/common match their TS behaviour (port `template-helpers.test.ts`).
- [ ] The registry resolves every template id to its placeholder object.
- [ ] No Android, I/O, clock, `Random`, default `Locale` or zone in `:engine`; Kover ≥ 90% for the new code.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-15, branch ticket/T004-engine-core

_(filled in by the agent when done)_
