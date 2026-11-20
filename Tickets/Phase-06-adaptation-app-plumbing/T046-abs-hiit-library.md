# T046 — ABS/HIIT library

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T037
**Covers:** PRD F8.1–F8.4, §4 D8; Sistem 4I; TECH §4.2 (`abs-hiit.ts`)

## What to build
`abshiit/AbsHiit.kt`, ported from `web/src/lib/engine/abs-hiit.ts`:
- **Levels:** ABS 1–6 (4–6 exercises per circuit, 2–3 rounds) and HIIT 1–3 (30/30 → 40/20 → 45/15 s, 6–10 rounds).
- **Placement per template:**
  - Letnji: ABS after every upper day except pyramids, HIIT after leg days;
  - Beast: ABS after upper slots 1 and 2;
  - Zimski: ABS-HIIT after leg days; weeks 4–5 and 7 have 2 rounds with 2–3 min rest, week 6 has one round;
  - deload: light ABS (level 1) on D2, half HIIT on D9.
- **Progression:** the level rises every 2 weeks and resets to level 1–2 in a new cycle.
- **Elbow rules:** no hanging exercises before L3; in L0–L1 the burpee becomes a half burpee without the push-up.

## Context for the agent
- Numbers are fixed in the library; they are never computed from maxes (F8.1).
- ABS/HIIT counts toward the budget (T041) and goes through the validator (T039). That integration happens in T074.

## Acceptance criteria
- [ ] Every `parity/abs-hiit.json` vector passes; the ported `abs-hiit.test.ts` passes.
- [ ] Elbow rule tests: no hanging exercise before L3; half burpee in L0–L1.
- [ ] Kover ≥ 90%.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-20, branch ticket/T046-abs-hiit-library
_(filled in by the agent when done)_
