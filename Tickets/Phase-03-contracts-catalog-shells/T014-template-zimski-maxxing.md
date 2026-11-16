# T014 — Template: Zimski MAXXING

**Phase:** 03 — Contracts, catalog & shells
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T004
**Covers:** Sistem 7.3 (incl. "MAXXING faza"), 11; PRD §3.2, F14.1; TECH §4.2 (`templates/zimski.ts`); D69, D70, D83

## What to build
The Zimski template `zimski_maxxing_v2` as data, filling T004's placeholder object. It has three phases:
- Adaptation: weeks 2–3, D8–21;
- Endurance: weeks 4–5, D22–35;
- MAXXING: weeks 6–7, D36–49:
  - top sets of Zs at 90 → 105%;
  - TH/BH holds `4 + 5s TH + 3 + 5s TH + 2`;
  - JR and 1-N-N-1 pyramids;
  - penalty sets;
  - N + A superset and a descending pyramid;
  - circular EMOM with reps decreasing each round;
  - leg complexes of 3–4 exercises;
  - ABS-HIIT 3.

## Context for the agent
- MAXXING from data is the **only** Zimski version. `zimski_design_v1` (the Intenzitet phase) is not ported (D83).
- Port from `web/src/lib/engine/templates/zimski.ts` without changing values; fill only your own file (D105).
- The `th_bh` and `penalty` block kinds are expanded in T037; here they are only specs.

## Acceptance criteria
- [ ] Serialized Zimski equals `parity/templates/zimski*.json`.
- [ ] The registry returns it for `zimski_maxxing_v2`; nothing references `zimski_design_v1`.
- [ ] `weeks` / `days` are a `val` or `by lazy`, never a getter that rebuilds the template on every call (review T090).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T014-template-zimski-maxxing

_(filled in by the agent when done)_
