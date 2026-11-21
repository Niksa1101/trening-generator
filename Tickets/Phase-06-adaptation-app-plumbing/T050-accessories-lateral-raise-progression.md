# T050 — Accessories engine: lateral raise & double progression

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T026, T041
**Covers:** PRD F20.3, F20.4; DB §3.9 (`accessory_progress`, `accessory_state`); AT17, AT18

## What to build
Accessory logic in `specialization/`, in its own files (T049 works in the same package).

**Lateral raise (`odrucenje_bucicama`):**
- Placement: Monday and Thursday after the main work; a third exposure on Saturday only with good tolerance.
- Start: 1–2 sets of 12–20 reps at 3–4 RIR, rest 60–90 s.
- Calibration: find the weight at which the bottom of the range is done at the target RIR with good technique. No 1RM.

**Double progression:**
1. Add reps within the range only when technique, RIR and tolerance are good.
2. When every set is at the top of the range in two comparable exposures, with no bad reaction the next day, propose the smallest available weight or height step (never both) and go back to the bottom of the range.
3. Add a set only after stable tolerance and within budget. Weight and sets never rise together.

**Other rules:**
- Deload and taper reduce accessories too; symptoms reduce or remove the provoking exercise immediately.
- Available dumbbell weights come from the equipment list.
- Progress carries across cycles (Max → Beast → Letnji) unless safety or equipment require recalibration.
- `accessory_state` transitions: `calibrating`, `progressing`, `holding`, `reduced`, `paused`.

## Acceptance criteria
- [x] AT17: two sessions at the top of the range at the target RIR → propose the smallest tolerated step; sets don't rise at the same time.
- [x] AT18: no dumbbells, or no budget → dropped with a reason.
- [x] Tests for calibration, the deload reduction, symptom removal and carry-over across cycles.
- [x] Deterministic; Kover ≥ 90%.
- [x] The exposure thresholds come from `RuleConfig.specialization.progressionExposuresAtTop` (2, PRD F20.3) and `exposuresPerWeekMax` (3, DB check 0–3), added by T091; no literal numbers in the logic.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-20, branch ticket/T050-accessories-lateral-raise-progression
Built in `:engine` package `specialization/`:
- `AccessoryProgression.kt`: `evaluateAccessoryProgression(input, config)` for `odrucenje_bucicama` and `decline_sklek`; states `calibrating/progressing/holding/reduced/paused`; proposals (`ACCESSORY_REPS_UP/LOAD_UP/SET_UP`) always `requiresConfirmation`. Thresholds from `RuleConfig.specialization.progressionExposuresAtTop` / `exposuresPerWeekMax`.
- `LateralRaise.kt`: `placeLateralRaise` (Mon+Thu after main work, Sat only with stable tolerance, up to `exposuresPerWeekMax`), omission with reason (`spec_no_equipment`, `spec_no_budget`, `accessory_omitted`), removal on symptoms/hard stop; wired into `applySpecialization` after incline rebalance (`SpecializationInput.lateralRaise`).
- `AccessoryProgress` got `targetReps`, `variantCode`, `tempo`, `band`, `unilateral`; `SpecializationMapper` maps them (extension point for T068/T074/T060).
- Decision: D172 (renumber if needed).
- Deviation: ticket "weight or height" is applied as load for lateral raise and support height for decline; no new RuleConfig fields needed (T091 already added them).
- Follow-ups: T068/T074 must feed `LateralRaiseWeekInput` (loads from equipment list, exposures from history, setsAllowedByDay from budget); persisting `AccessoryProgression.next` is app/data work.
- Verify: `./gradlew :engine:test :engine:koverVerify` (AccessoryProgressionTest AT17/AT18, `InjuryMapperTest` in :data), `./gradlew preCommit`.
