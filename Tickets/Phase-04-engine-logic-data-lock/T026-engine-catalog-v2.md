# T026 — Engine catalog v2: muscle tags, equipment, tissue & accessory exercises

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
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
- [ ] Legacy catalog parity still passes.
- [ ] Every exercise has muscle tags, equipment and a tissue classification (completeness test).
- [ ] The accessory exercise has no %-of-max base; trying to compute it from MAX[S] fails (test).
- [ ] Phase allowances agree with the elbow tables for forbidden families (test).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T026-engine-catalog-v2

_(filled in by the agent when done)_
