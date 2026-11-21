# T057 — Wizard I: autosave, goals, priorities, state & tolerated dose

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T018, T027, T034, T043
**Covers:** PRD §5 (onboarding steps 1–3), F13.1–F13.3, F7.4, §1.4; TECH §5.5 (`Wizard`); DB §3.1 (`wizard_draft`, `user_restriction`, `tolerated_reference`); D103; AT01

## What to build
The wizard framework and its first steps, filling T016's nested Wizard graph.

**Framework:**
- step indicator ("Korak N od M"), back and next;
- every step is saved to `wizard_draft` **immediately**;
- after a lock or process death, the wizard resumes at the saved step;
- known data is prefilled;
- only questions that affect the current decision are shown.

**Steps (D103 order):**
- **`goals`:** three 0–4 questions (Max, Izdržljivost, Izgled, PRD F13.2 wording), plus optional follow-ups: target result and date, preferred tests, maintain or progress, which goal matters most when scores tie.
- **`priorities`:** engine normalization (T027) shown as e.g. "Max 50%, Izgled 30%, Izdržljivost 20%"; editable proportions; the all-zero path.
- **`state`:**
  - limitations (`user_restriction`);
  - elbow injury yes/no with the medical disclaimer (PRD §1.4);
  - Hashimoto as optional context only, with thyroid status and the F13.3 guidance (unregulated or new symptoms → postpone intense work and see a doctor). It never lowers the load automatically.
- **`tolerated`** (only when elbow mode is on): per exercise, reps per set and/or total per session (`tolerated_reference`, source `wizard`).

## Context for the agent
- Inputs are validated at the UI → domain boundary (PRD §7).
- Plain words, no jargon in the main flow (F22.2).
- T064 adds the next steps; T075 adds the proposal and completion.

## Acceptance criteria
- [x] AT01 (first part): killing the process at any of these steps resumes there with no data lost (test).
- [x] Priorities sum to 100 with largest-remainder rounding, and edits are kept.
- [x] The disclaimer is shown when elbow injury is selected; the `tolerated` step is skipped without elbow mode.
- [x] Hashimoto never changes any dose (no engine input uses it as a factor; test).
- [x] Works at `fontScale` 2.0; one primary button per step.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T057-wizard-goals-priorities-state

**Built**
- `:data` `repo/WizardDraftRepository` (load / observe / `save(step, payloadJson)` in one transaction, `version + 1`, `completion_key` and `started_at` set on the first save); `SessionContainer.wizardDraftRepository(now)`; `WizardDependencies.draftRepository`.
- `:app` `feature/wizard/`: `WizardPayload` (+ `WizardPayloadCodec`; derived `priorities`, `restrictions`, `toleratedVolumes` for T075), `WizardFlow` (step order, `steps`, `position`, `next`/`previous`, `canProceed`), `WizardPriorities`, `TargetDate`, `WizardViewModel` (optimistic state, immediate serialized autosave), `WizardScreens` (frame: "Korak N od M", Nazad/Dalje, system back), `GoalsStep`, `PrioritiesStep`, `StateStep`, `ToleratedStep`, `WizardControls`, `strings_wizard.xml`.
- Tests: `WizardLogicTest` (payload codec, priorities incl. property test for sum 100, flow, tolerated, Hashimoto invariance), `WizardScreenTest` (Robolectric, fontScale 2.0, 360dp; kill-and-resume with a new ViewModel store at every step, back keeps answers, tolerated skipped without elbow, disclaimer, no horizontal scroll), `WizardDraftRepositoryTest`, `HashimotoNotAnInputTest` (`:engine`).

**Extension points (T064, T075)**
- Add fields at the end of `WizardPayload` (defaults, no draft migration). Add your step to `WizardStepContent` in `WizardScreens.kt` and to `WizardFlow.drawn` / `canProceed`; the step list and numbering already include all D103 steps.
- T075 reads `WizardPayload.priorities` (+ `goals.mostImportant` for `priority_tiebreak_goal`, `goals.targetDateText` via `TargetDate.parse`), `.restrictions` (-> `user_restriction`), `.toleratedVolumes` (-> `tolerated_reference`, source `wizard`), `state.elbowInjury`, `state.hashimoto` / `thyroidStatus` (write `thyroid_status` only when `hashimoto`), `state.medicalRestriction`. Nothing is written to those tables before `proposal`.

**Decisions:** D181-ui (placeholder numbering resolved after the rebase).

**Deviations / notes**
- Tolerated dose: 0 means "not entered" (no per-field null in the steppers); documented in D181. Restrictions are a fixed plain-language list, no free-text restrictions yet (follow-up for Podesavanja/`Lakat` tickets if needed).
- The first draft is created as soon as the wizard opens; `Danas` (T060) decides when to open `Wizard`. Nothing navigates to the wizard yet.
- `WizardScreen` is `internal`; `AppNavigationTest` uses `WIZARD_SCREEN_TAG` for the `Wizard` route instead of the placeholder tag.
- No instrumented tests (not requested); kill-and-resume is verified in Robolectric by re-creating the ViewModel store over the same database. TalkBack wording and the real keyboard for the target date field should be checked on the phone.

**How to verify (from `android/`):** `./gradlew preCommit`; `./gradlew :app:testDebugUnitTest --tests "dev.trening.app.feature.wizard.*"`, `:data:testDebugUnitTest --tests "*WizardDraftRepositoryTest"`, `:engine:test --tests "*HashimotoNotAnInputTest"`.
