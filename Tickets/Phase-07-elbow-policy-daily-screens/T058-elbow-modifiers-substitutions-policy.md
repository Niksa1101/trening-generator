# T058 — Elbow modifiers, substitutions & policy

**Phase:** 07 — Elbow policy & daily screens
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T015, T022, T037, T046
**Covers:** PRD F7.3, F7.5, F7.6, F7.10, F7.11, F7 PK, F8.4; Sistem 13.2–13.7; TECH §4.2 (`elbow/{modifiers,substitutions,policy}.ts`); D69, D70; AT25 (elbow part)

## What to build
The rest of the elbow port in `elbow/`:
- **Modifiers** (`modifiers.ts`):
  - sets: `max(2, round(sets × V))` (legacy rule);
  - pyramid peak × √V;
  - EMOM: sets × V and interval × the rest factor;
  - percentage: `min(%, cap)`.
- **Substitutions** (`substitutions.ts`):
  - chin-up → neutral grip;
  - wide or overhand grip → neutral or Australian;
  - skullcrusher → incline push-up;
  - AZ removed until L4;
  - pull-up with max < 8 → band-assisted pull-up;
  - BH → TH in L0–L1;
  - the P0–P4 pre-exercises replacing the whole dips family (back in P4, or after P4 has been stable for 2 weeks for bench and bar dips);
  - ABS/HIIT hanging and burpee rules.
- **Policy** (`policy.ts`), the orchestration:
  - projection over the cycle's weeks;
  - elbow deload weeks after every 3 development weeks (the template pauses);
  - MAXXING in L0/P0: no penalty, no BH, no dips;
  - L0–L2: slot 3 is EMOM only.

## Context for the agent
- This is the **legacy** elbow behaviour: reproduce TS 1.1.0 exactly (parity). Where PRD v2 is stricter (D11 tolerated dose as a reference, D13 penalty in L4, a final dose of 0), the v2 injury engine (T038) and validator (T039) enforce it inside `buildWeek` (T074). Don't change legacy output here; note any such case in completion notes.

## Acceptance criteria
- [ ] Every modifier, substitution and policy vector in `parity/elbow.json` passes; the ported `elbow.test.ts` passes.
- [ ] F7 PK checks on generated L0 days:
  - no pull above 60%;
  - no AZ, MAX, top, myo, penalty, chin-up or skullcrusher;
  - EMOM interval ≥ 60 s;
  - no two pull days in a row;
  - P0 has no dips.
- [ ] Kover ≥ 90%.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T058-elbow-modifiers-substitutions-policy

_(filled in by the agent when done)_
