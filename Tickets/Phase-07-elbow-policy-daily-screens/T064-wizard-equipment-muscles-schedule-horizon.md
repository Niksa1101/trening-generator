# T064 — Wizard II: equipment, muscles, schedule & horizon

**Phase:** 07 — Elbow policy & daily screens
**Status:** in-progress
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
- [ ] Validation errors are in plain Serbian and block "next" until fixed; the elbow rule is enforced.
- [ ] Defaults are prefilled and editable; the muscle default is saved only after confirmation.
- [ ] Autosave and resume work for each new step (process-kill test).
- [ ] Works at `fontScale` 2.0.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-22, branch ticket/T064-wizard-equipment-muscles-schedule-horizon

_(filled in by the agent when done)_
