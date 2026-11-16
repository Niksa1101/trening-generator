# T009 — Engine v2 contracts, enums, RuleConfig & facade stubs

**Phase:** 03 — Contracts, catalog & shells
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T004, T005
**Covers:** TECH §4.4, §4.5, §4.7, §4.8, §4.9, §5.3 (types); DB §2.2, §2.3; PRD F21, §3; D85, D100, D105

## What to build
All shared v2 types in `:engine`, so the v2 engine tickets can run in parallel:
- **Enums:** every enum from DB §2.2, with codes exactly as in DB (D100).
- **Reason codes:** the `ReasonCode` catalog per D100.
- **Provenance types:** `Modification`, `PipelineStage`, `Scope`, `RuleRef`, `ItemRef`, `Dose`, `EngineStamp`.
- **Rule config:** `RuleConfig` `rules-2026.11-v1` with every heuristic from TECH §4.8 and PRD v2, plus `combinable` pairs; `RuleOverrides` (closed key list with `[min, max]`, deterministic merge); the `RuleConfigs.byId` registry; config hash = SHA-256 of the JCS form (T005).
- **Template metadata:** `TemplateMeta` (template id/version → goal, development weeks 6/7/6).
- **Hash helper:** v2 `inputsHash` = `sha256(JCS({input, ruleConfigId, overrides, on}))`.
- **Facade:** `Engine.kt` with every function in TECH §4.4, each one delegating to a function in its package. Each package function and its input/output types are stubs in that package's own files.

## Context for the agent
- **Prefactor (D105):** the facade is written once here; implementing tickets edit only their package files. Give each facade function its own model file (`readiness/ReadinessModels.kt`, `readiness/RetestModels.kt`, `periodization/MacrocycleModels.kt`, `periodization/NextCycleModels.kt`, `trainingmax/…`, `week/…`, `injury/…`, `specialization/…`, `validation/…`, `state/…`, `today/…`, `legacy/…`), so two tickets in the same package don't collide.
- A stub body is `TODO("TNNN")`, naming the implementing ticket:
  - `buildMacrocycle`: T027; `recommendNextCycle`: T042; `resolveTests`: T028; `buildWeek`: T074;
  - `evaluateReadiness`: T047; `evaluateRetestReadiness`: T048; `evaluateInjury`: T038; `validatePlan`: T039;
  - `generateCycle` / `recomputeFrom`: T068; `generateTestWeek`: T021; `proposePhase`: T022;
  - `transition`: T023; `resolveNextAction`: T024.
- **Exception:** `applySpecialization` returns its draft unchanged with no modifications, so T074 can integrate before T049/T050 land. Document this in the code.
- Stub types are real data classes with the fields the docs make clear. Implementing tickets may extend them in their own files.
- `RuleConfig` and `ReasonCode` are append-only for later tickets (README §5). Hard-stop rules (F17 symptoms) have no override key (AT11).
- `TemplateMeta` is enough for periodization (T027) to plan without the template data.

## Acceptance criteria
- [ ] All DB §2.2 enums exist with exact codes; a test compares them to a list copied from DB §2.2.
- [ ] Every `ReasonCode.code` matches `^[a-z][a-z0-9_]*$` and is unique; the catalog contains every DB §2.3 code and the renamed TECH §4.7 codes listed in D100 (test).
- [ ] `RuleConfig` v1 contains every TECH §4.8 heuristic with its unit documented; `ruleConfigHash` is stable (test against a pinned value).
- [ ] `RuleOverrides` rejects unknown keys and out-of-range values; no hard-stop key is overridable.
- [ ] `Engine.kt` compiles with every TECH §4.4 signature. Each stub throws `NotImplementedError` naming its ticket (tested), except `applySpecialization`, which is the identity (tested).
- [ ] `EngineStamp` and the v2 `inputsHash` are deterministic: same input, config and date give the same hash; a different `on` gives a different hash.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T009-engine-v2-contracts-facade

_(filled in by the agent when done)_
