# T064 — Wizard II: equipment, muscles, schedule & horizon

**Phase:** 07 — Elbow policy & daily screens
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T057
**Covers:** PRD §5 (step 2 rest, step 4), F13.3, F20.1, F3.4; DB §3.1 (`equipment_item`), §3.9 (`specialization_target`); D103

## What to build
The next wizard steps, using T057's framework (autosave and resume included):
- **`equipment`:** pull-up bar, dip bars, low bar, dumbbells with the exact available weights, bands, support heights.
- **`muscles`:** muscle groups that lag behind and their priority (maintain / develop / high). Prefilled with `chest_upper` and `delt_side` at high; saved only on confirmation.
- **`schedule`:**
  - the default 5-day schedule (Mon upper, Tue legs, Wed rest, Thu upper, Fri legs, Sat upper, Sun rest);
  - an editable 7-day grid with validation: 2–4 upper and 1–2 leg days; in elbow mode no two upper days in a row, including Sunday → Monday;
  - a preview of the slot mapping (legacy mapping, T015).
- **`horizon`:** 12, 26 or 52 weeks (default 26); start date, default next Monday.

## Acceptance criteria
- [x] Validation errors are in plain Serbian and block "next" until fixed; the elbow rule is enforced.
- [x] Defaults are prefilled and editable; the muscle default is saved only after confirmation.
- [x] Autosave and resume work for each new step (process-kill test).
- [x] Works at `fontScale` 2.0.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-22, branch ticket/T064-wizard-equipment-muscles-schedule-horizon

**Built** (`:app` `feature/wizard/`)
- `WizardSetupAnswers.kt`: model and rules for the four steps (`EquipmentAnswers`, `DumbbellWeight`, `MuscleAnswers`, `ScheduleCheck`/`ScheduleProblem`, `Horizon`, `StartDate`, `HorizonAnswers`) plus `confirmMuscles` / `withEquipment`.
- `EquipmentStep`, `MusclesStep`, `ScheduleStep`, `HorizonStep`; `WizardChipChoice` and `WizardRemovableRow` in `WizardControls.kt`; strings in `strings_wizard.xml`; `WizardFlow` (`drawn`, `canProceed`) and `WizardViewModel.next` (confirms muscles) updated.
- Tests: `WizardSetupLogicTest` (incl. all 3^7 schedules x both modes against engine `validateSchedule`), `WizardScreenTest` (new tests per step: kill-and-resume with a new ViewModel store, elbow rule incl. Sunday -> Monday, fontScale 2.0, no horizontal scroll, chip >= 48dp), `WizardLogicTest` (old "equipment is not drawn" assertion replaced).

**Extension points for T075** (all derived from `WizardPayload`, nothing is written to the DB before `proposal`)
- `equipmentItems: List<EquipmentDraft>` (kind, label, `loadG` grams, quantity, heightCm, resistanceRank = position from weakest) -> `equipment_item`.
- `specializationTargets: List<SpecializationDraft>` -> `specialization_target` (source `engine`); empty until the muscles step was confirmed with "Dalje".
- `resolvedSchedule` (7 days), `horizon.weeks`, `horizon.startDate(today)` (null if invalid; the step blocks "Dalje" until valid).
- `WizardStep.PROPOSAL` and `BACKUP` still show the "stize uskoro" note (T075).

**Decisions:** D188-ui (renumbered after rebase).

**Deviations / notes**
- Muscles: all 15 `MuscleGroup` values are offered although the engine only acts on `chest_upper` and `delt_side`; the screen says so (D188). Confirmation is the "Dalje" press, no extra button.
- Defaults: pull-up bar and dip bars are pre-enabled, low bar is off; start date accepts any date from today up to 366 days ahead (non-Monday gets a note).
- No instrumented tests (not requested); kill-and-resume is verified in Robolectric. The decimal keyboard for dumbbell kg and the date field should be checked on the phone.

**Follow-ups:** T075 must read the derived properties above; if the engine starts handling more muscle groups, update the note in `wizard_muscles_note_body`.

**How to verify (from `android/`):** `./gradlew preCommit`; `./gradlew :app:testDebugUnitTest --tests "dev.trening.app.feature.wizard.*"`.
