# T026 — Engine catalog v2: muscle tags, equipment, tissue & accessory exercises

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009, T010
**Covers:** PRD F17 (tissue classification), F20.1, F20.3, F20.4; TECH §4.2 (exercises v2 fields); DB §2.2 (`muscle_group`, `equipment_kind`); D95

## What to build
The v2 fields of the exercise catalog:
- **Every exercise** gets:
  - direct and indirect muscle tags (`muscle_group` codes);
  - required equipment (`equipment_kind`);
  - a tissue classification, i.e. which structures it loads (elbow outer/inner, shoulder…);
  - whether it is allowed in each L/P phase, derived from the elbow tables where possible.
- **New exercise** `odrucenje_bucicama` (PRD `db_lateral_raise`): weight in grams per dumbbell, no max test, never computed from a % of a max.
- **`decline_sklek`** (PRD `decline_pushup`): support height in cm and variant.
- **`incline` exercises** are marked as usable as a rehab substitution.

## Context for the agent
- Add the fields with defaults so legacy output doesn't change. The `parity/catalog.json` comparison must still pass; compare only the legacy fields, or ignore the new ones via the harness.
- The validator (T039), specialization (T049/T050) and budget (T041) read these fields.
- Only verified exercises: no generated exercises outside the library (F20.1).

## Acceptance criteria
- [x] Legacy catalog parity still passes.
- [x] Every exercise has muscle tags, equipment and a tissue classification (completeness test).
- [x] The accessory exercise has no %-of-max base; trying to compute it from MAX[S] fails (test).
- [x] Phase allowances agree with the elbow tables for forbidden families (test).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T026-engine-catalog-v2

**Built (`android/engine/src/main/kotlin/dev/trening/engine/`):**
- `catalog/Exercises.kt`: `Exercise` has v2 fields with defaults (`directMuscles`, `indirectMuscles`, `equipment`, `tissues`, `allowedElbowPhases`, `allowedDipsPhases`, `entryStableWeeks`, `loadParam`, `hasVariant`, `rehabSubstitute`, `requiresTolerance`) plus `percentOfMax` and `isAllowedIn(elbow, dips)`. `EXERCISES` merges the v2 data at init. New `percentBase(code, override)` throws `EngineException("no_max_base")` for the accessory (also with `S`) and for any exercise without a base; the block dispatcher (T020/T058) should use it instead of reading `defaultBase` directly.
- `catalog/ExerciseTags.kt`: `Tissue`, `LoadLevel`, `TissueLoad`, `LoadParam`, exhaustive `tagsFor(ExerciseCode)`, and the phase allowance derivation (`allowedElbowPhases`, `allowedDipsPhases`, `entryStableWeeks`) from Sistem 13.2/13.5/13.6 and PRD F8.4.
- `model/ExerciseCodes.kt`: `ExerciseCode.ODRUCENJE_BUCICAMA` and `ExerciseFamily.AKCESORIJA`, both appended after the TS values. Decline: `support_height_cm` + variant. Incline (`incline_sklek`, `uski_incline_sklek`): `rehabSubstitute`.

**Extension points:** T039 reads `tissues` / `allowedElbowPhases` / `allowedDipsPhases`; T041/T049/T050 read `directMuscles` / `indirectMuscles` / `equipment` / `loadParam` / `requiresTolerance`. A new `ExerciseCode` fails to compile until `tagsFor` covers it.

**Decisions:** D144-engine "v2 katalog vezbi: tagovi, tkivo, dozvole faza, accessory (T026)".

**Deviations:**
- Phase allowances are derived in the catalog from the Sistem tables, not imported from the Kotlin elbow tables: T022 was still in progress. The test compares them to forbidden lists transcribed from Sistem 13, so a later cross-check against T022's tables (T058/T039) is optional.
- `exercisesByPattern(POTISAK)` now also returns the accessory; `CodesTest`/`ExercisesTest` accept the v2 code and family after the TS values and compare only legacy keys/exercises against `catalog.json`.

**Follow-ups:** `entryStableWeeks` (AZ in L4, bench dips / bar dips in P4) is data only: the "stable 2 weeks" check belongs to the elbow policy (T058) and validator (T039).

**How to verify (from `android/`):** `./gradlew preCommit`. Tests: `ExerciseCatalogV2Test` (completeness, accessory, phase allowances, JSON), `ExercisesTest` (legacy parity), `CodesTest`.
