# T009 — Engine v2 contracts, enums, RuleConfig & facade stubs

**Phase:** 03 — Contracts, catalog & shells
**Status:** done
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
- [x] All DB §2.2 enums exist with exact codes; a test compares them to a list copied from DB §2.2.
- [x] Every `ReasonCode.code` matches `^[a-z][a-z0-9_]*$` and is unique; the catalog contains every DB §2.3 code and the renamed TECH §4.7 codes listed in D100 (test).
- [x] `RuleConfig` v1 contains every TECH §4.8 heuristic with its unit documented; `ruleConfigHash` is stable (test against a pinned value).
- [x] `RuleOverrides` rejects unknown keys and out-of-range values; no hard-stop key is overridable.
- [x] `Engine.kt` compiles with every TECH §4.4 signature. Each stub throws `NotImplementedError` naming its ticket (tested), except `applySpecialization`, which is the identity (tested).
- [x] `EngineStamp` and the v2 `inputsHash` are deterministic: same input, config and date give the same hash; a different `on` gives a different hash.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T009-engine-v2-contracts-facade

**Built (`android/engine/src/main/kotlin/dev/trening/engine/`):**
- `model/DbCodes.kt`: all DB §2.2 enums plus the DB §2.1 enums without a TS twin (`PhaseKind`, `PhaseDecisionKind`, `PainMoment`, `Side`, `PainLocation`). `Codes.kt`: `WeekKind` + `taper/reaktivni_deload/bridge/pauza/kalibracija`, `TestProtocol` (DB `test_method`) + `submaks_rir/kalibracija`, after the TS values. DB `day_role` is `TrainingDayRole` (`DayRole` = TS upper/noge already exists). `WizardStep` follows D103.
- `model/ReasonCode.kt` (75 codes: DB §2.3 + un-renamed TECH §4.7, D100). `model/Provenance.kt` (`Modification`, `PipelineStage`, `Scope`, `RuleRef`, `ItemRef`, `Dose`), `model/EngineStamp.kt`, `model/Drafts.kt` (`DraftDay`, `WeekDraft`, `PlanDraft`), `model/LocalDateIso.kt` (ISO `LocalDate` serializer for v2 models).
- `rules/`: `RuleConfig` (+ groups, units in names/KDoc), `RuleConfigs` (`V1` = `rules-2026.11-v1`, `byId`, `get`, `current`, `canonicalJson`, `hash`), `RuleOverrideKey` + `RuleOverrides` (`of`, `fromJson`, `merge`, `applyTo`, `between`, `toJson`).
- `provenance/EngineStamps.kt`: v2 `inputsHash` (`inputsPreimage`/`inputsHash`), `overridesOf`, `create(input | serializer+input, config, on)`.
- `templates/TemplateMeta.kt`: `TemplateMeta`, `TemplateMetas` (`all`, `forGoal`, `forTemplate`, `byVersion`), derived from the `Templates` registry without touching `weeks`.
- `Engine.kt`: `object Engine` with every TECH §4.4 function, each delegating to its package function. Stubs (`TODO("Tnnn")`) with one function file + one model file each: `periodization/` (T027, T042), `trainingmax/` (T028), `week/` (T074), `readiness/` (T047 `EvaluateReadiness`/`ReadinessModels`, T048 `EvaluateRetestReadiness`/`RetestModels`), `injury/` (T038, holds `SafetyConstraints`), `validation/` (T039), `state/` (T023), `today/` (T024), `elbow/PainRule*.kt` (T022), `legacy/LegacyGenerator.kt` (T068), `legacy/TestWeekGenerator.kt` (T021). `specialization/ApplySpecialization.kt` is the identity until T049/T050.

**Extension points:** implementing tickets replace only the body in their function file and may add fields (with defaults) in their own model file. Engine functions take the *effective* config (`RuleOverrides.applyTo(RuleConfigs.get(id))`); build stamps with `EngineStamps.create(Input.serializer(), input, config, on)`. When a stub is replaced, delete its row in `EngineFacadeTest.stubs`. Adding a field to `RuleConfig` v1 before T088 means updating `V1_HASH` in `RuleConfigTest`. Shared samples for tests: `V2Samples` (test).

**Decisions:** D125-engine "v2 ugovori, enum-i i fasada (T009)", D126-engine "`RuleConfig` v1, korisnički pragovi i heš (T009)". Code comments in `rules/RuleConfig.kt` and `RuleConfigTest` reference the second one as `D126-engine`; renumber them too.

**Deviations:**
- `Engine.proposePhase` has a 4th parameter `options: ProposeOptions` (TS needs the cycle start); the package function takes the date as an ISO string like the TS port.
- `validatePlan` / `applySpecialization` outcomes carry no `EngineStamp` (no evaluation date in their TECH signatures); the caller's stamp (`buildWeek`, `evaluateReadiness`) covers them.
- `CodesTest` (T004) was changed to accept the v2 values after the TS prefix of `WEEK_KINDS` / `TEST_PROTOCOLS`.
- Code vs. blocker notes: no differences found.

**Follow-ups:** T036 needs Serbian text for all 75 `ReasonCode`s plus `NextActionKind`/`BannerKind`; T030–T033 replace `String` enum columns with these enums; `ExerciseCode` has no `odrucenje_bucicama` yet (T026).

**How to verify (from `android/`):** `./gradlew preCommit` (green; `:engine` line coverage 97%). Tests: `EngineFacadeTest`, `DbCodesTest`, `CodesTest`, `ReasonCodeTest`, `RuleConfigTest`, `RuleOverridesTest`, `EngineStampsTest`, `ContractsJsonTest`, `TemplateMetaTest`.
