# T050 — Accessories engine: lateral raise & double progression

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** in-progress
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
- [ ] AT17: two sessions at the top of the range at the target RIR → propose the smallest tolerated step; sets don't rise at the same time.
- [ ] AT18: no dumbbells, or no budget → dropped with a reason.
- [ ] Tests for calibration, the deload reduction, symptom removal and carry-over across cycles.
- [ ] Deterministic; Kover ≥ 90%.
- [ ] The exposure thresholds come from `RuleConfig.specialization.progressionExposuresAtTop` (2, PRD F20.3) and `exposuresPerWeekMax` (3, DB check 0–3), added by T091; no literal numbers in the logic.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-20, branch ticket/T050-accessories-lateral-raise-progression
_(filled in by the agent when done)_
