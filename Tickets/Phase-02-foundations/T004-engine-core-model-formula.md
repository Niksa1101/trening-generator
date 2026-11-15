# T004 — Engine core: model types, block contracts, formula & template helpers

**Phase:** 02 — Foundations
**Status:** done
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
- [x] Every `input` and `output` in `parity/cycle-*.json`, `recompute-*.json` and `testweek-*.json` deserializes into the Kotlin model and serializes back to an equal JSON tree (nulls ≡ absent).
- [x] Formula functions match every `units.json` vector (`reps`, `descendingFromBottom`, `pyramidPeakByVolume`, `peakBySumPct`, `scaleSets`/`scalePeak`) and the Sistem examples in TECH §10.2:
  - Z 45 → 27 / 32 / 41;
  - S 86 → 35 / 18;
  - S 58 → 30 / 27 / 24 / 21 / 18;
  - Z 43 at 3.5×MAX → peak 17.
- [x] `jsRound` matches JS `Math.round` for negative and `.5` inputs; `kotlin.math.round` appears nowhere in `:engine` (checked with grep; noted in completion notes).
- [x] Template helpers/common match their TS behaviour (port `template-helpers.test.ts`).
- [x] The registry resolves every template id to its placeholder object.
- [x] No Android, I/O, clock, `Random`, default `Locale` or zone in `:engine`; Kover ≥ 90% for the new code.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-15, branch ticket/T004-engine-core

**Built (all in `android/engine/src/main/kotlin/dev/trening/engine/`):**
- `model/`: `Codes.kt` and `ExerciseCodes.kt` (every v1 enum with `code` + `@SerialName`, interface `Coded`, `fromCode`), `Specs.kt` (`ItemSpec`, `RestSpec`, `PeakSpec`/`LadderTarget`, 22 `BlockSpec` subtypes, `TemplateDay/Week`, `TestDaySpec`, `EffectiveMax`, `MaxTable`, `Schedule`), `Generated.kt` (`GeneratedPlan/Day/Week/Block/Item`, `OmittedDay`, `SetFormula`, `BlockMeta` = `JsonObject`), `BlockMeta.kt` (typed accessors), `LegacyInputs.kt` (`CycleInput`, `TestWeekInput/Plan`, `TestInput`, `PhaseHistoryEntry`...), `BlockContracts.kt` (`BlockModifiers`, `PartialModifiers`, `IDENTITY_MODIFIERS`, `PctQuery`, `VolumeQuery`, `DraftItem`, `ExpandContext`), `EngineException.kt`, `EngineJson.kt`.
- `formula/`: `JsMath.kt` (`jsRound`, `jsRoundInt`, `normalize`, `ceilSafe`, `roundPct`), `Formula.kt` (`reps`, descending, pyramids/ladders, `peakBySumPct`, `scaleScheme`, `expandGroups`, myo, volume units, plus `scaleSets`/`scalePeak`).
- `templates/`: `Common.kt` (`sec`, `upTo`, `at`, ABS/HIIT placeholders), `Helpers.kt` (`blockItems`, heavy grip, `withoutAZ*`, `templateDay`), `TemplateDefinition.kt`, `Templates.kt` (registry), placeholder objects `LetnjiTemplate`, `BeastTemplate`, `ZimskiTemplate`, `DeloadTemplate`, `TestWeekTemplate` (each in its own `*Template.kt`).

**Extension points for later tickets:**
- T012/T013/T014/T021: replace only `TODO(...)` in your `*Template.kt` file (`weeks`, `DeloadTemplate.weeks`, `TestWeekTemplate.days`); do not edit `Templates.kt`.
- T011/T015/T020/T022/T058: import `TestInput`, `ElbowPhases`, `PhaseHistoryEntry`, `ToleratedVolume`, `BlockModifiers`/`PartialModifiers`/`PctQuery`/`ExpandContext`, `DraftItem` from `model/` (do not redefine). `composeModifiers` (T015) works on `PartialModifiers`. `scaleSets`/`scalePeak` are in `formula/` (T058 imports them).
- T009: extend `WeekKind` and `TestProtocol` with the v2 values (D100) and add the v2 enums.
- `ModelFixtureSupport` (test) is a small null-stripping JSON comparer; T005 provides the shared harness.

**Decisions:** D119 (engine: model, JSON config, template registry).

**Deviations:**
- `jsRound` is exact JS `Math.round` rather than literal `floor(x + 0.5)` (same results except at `0.49999999999999994` and |x| >= 2^52).
- `reps`/`pyramidScheme` vectors where TS rejects a non-integer MAX/peak (`1.5`, `501.5`, `2.5`) cannot be expressed with `Int` parameters; the test accepts them as "rejected by type".
- `BlockMeta` is a `JsonObject` alias with typed accessors, not a data class (meta keys vary per template).
- `kotlin.math.round`: `grep -rn "kotlin.math.round" android/engine/src/main` finds only a comment in `JsMath.kt`; `EngineHygieneTest` also scans `src/main` for it, clock, `Random`, default locale/zone, I/O, Android imports and `!!`.

**Follow-ups:** none blocking. `penalty` meta never occurs in the cycle fixtures (only covered by a decode unit test); the Letnji template sets `heavyGrip` by hand, so it is not always equal to `hasHeavyGrip(blocks)` (Beast and Zimski are).

**How to verify (from `android/`):** `./gradlew preCommit` (green). Line coverage for `:engine` is about 92% (`koverVerify` minBound 90). Test classes: `ModelRoundTripTest` (every `cycle-*`, `recompute-*`, `testweek-*`, template, deload, test-week and `blocks.json` input/output round-trips), `FormulaUnitsTest` (all `units.json` sections), `FormulaTest` (Sistem examples: Z 45 -> 27/32/41, S 86 -> 35/18, S 58 -> 30/27/24/21/18, Z 43 at 3.5xMAX -> 17), `JsMathTest`, `TemplateHelpersTest` (port of `template-helpers.test.ts`), `TemplatesRegistryTest`, `CommonTest`, `CodesTest`, `BlockMetaTest`, `BlockContractsTest`, `EngineHygieneTest`.
