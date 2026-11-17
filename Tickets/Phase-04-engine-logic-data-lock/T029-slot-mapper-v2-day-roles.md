# T029 — Slot mapper v2: day roles & SLOT provenance

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009, T015
**Covers:** PRD F15.1, F3.4; TECH §4.5 step 4; PRD §25 Sprint 0 ("slot conflict top/myo"); D30, D69

## What to build
A `week/` slot mapper that wraps the legacy mapping (T015) and adds:
- **Day roles** (F15.1): `performance`, `strength_control`, `volume_hypertrophy`, `volume_endurance`, `density_technique`, `rest`, `test`.
- **A `Modification` record for every change the mapping makes:** `slot_heavy_cap`, `slot_deheavy`, `slot_omitted`, `slot_emom_only`.
- **The slot-2 conflict rule:** the heaviest stimulus on slot 2 becomes a submaximal variant on the same day or is left out, never moved or duplicated. Example: Zimski Day 4 myo → flat 70 / 60 / 50; penalty → flat 70% Zs.

## Context for the agent
- Day roles are labels and local budget rules over the existing mapping, not extra templates (F15.1).
- The Saturday density slot is also checked against recovery for Monday (F15.1). Expose that as data for the budget (T041); don't implement the budget here.
- Modification order must be deterministic (AT26).

## Acceptance criteria
- [ ] Zimski Day 4 on slot 2 gives the submaximal variant with matching `Modification` records.
- [ ] Omitted blocks never appear on another day (test over all `parity/schedule.json` inputs).
- [ ] The default schedule gets the F15.1 roles; 2- and 4-upper schedules get sensible roles (documented).
- [ ] Deterministic order of modifications; Kover ≥ 90%.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T029-slot-mapper-v2-day-roles

_(filled in by the agent when done)_
