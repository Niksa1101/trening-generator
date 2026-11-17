# T029 — Slot mapper v2: day roles & SLOT provenance

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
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
- [x] Zimski Day 4 on slot 2 gives the submaximal variant with matching `Modification` records.
- [x] Omitted blocks never appear on another day (test over all `parity/schedule.json` inputs).
- [x] The default schedule gets the F15.1 roles; 2- and 4-upper schedules get sensible roles (documented).
- [x] Deterministic order of modifications; Kover ≥ 90%.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T029-slot-mapper-v2-day-roles

**Built (`android/engine/src/main/kotlin/dev/trening/engine/week/SlotMapper.kt`):** `mapSlots(templateWeek, schedule, weekIndex, config, SlotMapOptions)` wraps the legacy `mapWeek` (T015, untouched) and returns `SlotMapResult(week, days: List<SlotDay>, modifications, preHeavyRecovery)`.
- `dayRoleOf(DayRole, slot)` and `SlotDay.role` (`TrainingDayRole`): default schedule gives exactly the F15.1 table (pon performance, uto strength_control, cet volume_hypertrophy, pet volume_endurance, sub density_technique, rest otherwise). 2 upper = performance + volume_hypertrophy; 4 upper = performance / volume_hypertrophy / density_technique / volume_hypertrophy; one leg day = strength_control. `test` is not assigned here (test weeks are not schedule-mapped): T074/T021 set it.
- `Modification` records (stage `slot`, `seq` from 1, local to step 4): `slot_omitted`, `slot_deheavy`, `slot_emom_only`, `slot_heavy_cap`. Slot 2 conflict: Zimski Day 4 myo -> flat 70/60/50 and MAXXING penalty -> flat 70% Zs, each with a `slot_deheavy` record (before/after dose, `kind`, `templateBlock`). Details of block/item indexing, args and keys are in D153.
- `PreHeavyRecovery` (Saturday vs. next slot 1) is plain data for the budget (T041).

**Extension points:** T074 (`buildWeek`) calls `mapSlots`, takes `days[].mapped.templateDay` for expansion with `slotModifiers(day.mapped.caps)` and copies `role` into `DraftDay.role`; it offsets `seq` when merging modifications from other steps. T041 reads `preHeavyRecovery`.

**Decisions:** D153 (see DECISIONS.md, "Slot Mapper v2").

**Deviations / notes:** `slot_heavy_cap` records appear only when the cap really lowers a percentage; in the parity templates this never happens (Day 1 is always slot 1), so that case is tested on a synthetic template week. `slot_omitted` uses `SKIP_SESSION` (no `AdjustmentAction` for an unscheduled template day). Code vs. blocker notes: no differences found.

**Follow-ups:** none new (the `slotOrder bez upper dana` fixture export fix from T015 is still open).

**How to verify (from `android/`):** `./gradlew preCommit`; `./gradlew :engine:test --tests 'dev.trening.engine.week.*'`. `SlotMapperTest` runs all 227 valid `mapWeek` vectors of `parity/schedule.json` through `mapSlots` (omitted days never placed or duplicated, one `slot_omitted` per omission, deterministic `seq` and per-day order, legacy `MappedWeek` unchanged).
