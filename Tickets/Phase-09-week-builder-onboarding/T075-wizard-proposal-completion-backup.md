# T075 — Wizard III: proposal, completion & backup step

**Phase:** 09 — Week builder & onboarding
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T027, T028, T051, T064, T069
**Covers:** PRD §5 (steps 5–6), F13.1, F13.3 PK, F12.6, F14.2; TECH §8.6 (`POST_NOTIFICATIONS`); DB §5.9 (macrocycle `draft → active`); D103; AT01

## What to build
The last wizard steps.

**`proposal`:**
- shows the `buildMacrocycle` result: priorities, cycle order, realistic dates, and the horizon warning with its options;
- shows the first challenge, with allowed alternatives and their consequences.

**One confirmation** runs a single transaction (`wizard_draft.completion_key`) that creates:
- `training_profile`, equipment, restrictions, tolerated references, specialization targets and the `rule_config`;
- the active macrocycle with its revision;
- the first cycle in `testing` or `calibrating`, with the initial test battery from `resolveTests`;
- in elbow mode, the `injury_state` with the L0/P0 initial phase decision.

The draft then moves to the `backup` step.

**`backup`:**
- choose a folder and a backup password (entered twice) using T069's components, or pick "Kasnije" with a warning;
- request `POST_NOTIFICATIONS` with an explanation;
- the draft is deleted.

Danas then shows "Test".

## Acceptance criteria
- [x] Completion creates exactly the F13.3 PK set (profile, three priorities, macrocycle, first-cycle proposal) and one next action.
- [x] A double confirm is idempotent; killing the process during completion leaves either nothing or everything (test).
- [x] AT01 end to end: first start → wizard → resume after a kill → the first test day.
- [x] "Kasnije" → the 14-day backup warning logic applies (T069).
- [x] A denied notification permission only disables notifications; reminders stay in the app.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-23, branch ticket/T075-wizard-proposal-completion-backup

- The proposal shows the selected first cycle, provisional sequence, actual dates, and horizon choices. Selecting an alternative preserves the priorities and recomputes the proposed dates.
- One Room transaction with the saved completion key creates the setup records, confirms the first revision, activates the macrocycle and cycle, creates the initial battery, and moves the draft to backup. Elbow onboarding records both initial phase decisions.
- The backup step reuses the T069 folder picker and password form. Finishing with “Kasnije” hands off to Danas and its existing backup reminders. Notification permission affects OS notifications. The initial test is driven by its scheduled battery before plan generation (T078).
- Decision D204. `WizardCompletionTest` and `WizardScreenTest` verify the transactional rollback and replay, resumed backup step, denied notifications, warning handoff and first test (AT01). After separate checks of the existing workout screen tests, the full `./gradlew preCommit --max-workers=2` passed on current local main.
