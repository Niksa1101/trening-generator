# T057 — Wizard I: autosave, goals, priorities, state & tolerated dose

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** in-progress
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
- [ ] AT01 (first part): killing the process at any of these steps resumes there with no data lost (test).
- [ ] Priorities sum to 100 with largest-remainder rounding, and edits are kept.
- [ ] The disclaimer is shown when elbow injury is selected; the `tolerated` step is skipped without elbow mode.
- [ ] Hashimoto never changes any dose (no engine input uses it as a factor; test).
- [ ] Works at `fontScale` 2.0; one primary button per step.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T057-wizard-goals-priorities-state

_(filled in by the agent when done)_
