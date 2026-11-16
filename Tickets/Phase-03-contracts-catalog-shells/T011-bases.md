# T011 — Bases: maxes, derived values, band & minimums

**Phase:** 03 — Contracts, catalog & shells
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T004
**Covers:** TECH §4.2 (`bases.ts`); PRD F2.4, F2.5; Sistem 2.4, 3

## What to build
`bases/Bases.kt`, ported from `web/src/lib/engine/bases.ts`. It decides which base value each exercise uses:
- `resolveMaxes`;
- derived maxes: N = ⌈0.8 × Z⌉, Zs = ⌈1.1 × Z⌉, Ps = ⌈1.2 × P⌉;
- the band and minimum rules: Z, Zs, N or P < 5, S < 15, A < 10 → band retest;
- BUR fallback: a Beast EMOM with burpees uses a fixed 5 reps;
- AZ < 5 or empty → plan "without absolute pull-up";
- the RIR bonus.

## Context for the agent
- Derived values carry a flag saying they are derived; they're never presented as measured (F2.5).
- This is legacy behaviour (TS 1.1.0). The v2 observed/estimated/training-max split is T028; don't mix it in here.
- Port `bases.test.ts`.

## Acceptance criteria
- [ ] Every vector in `parity/bases.json` passes.
- [ ] Tests for each derived formula, each minimum threshold, BUR missing and AZ < 5.
- [ ] Derived values are flagged in the output.
- [ ] Kover ≥ 90% for `bases/`.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T011-bases

_(filled in by the agent when done)_
