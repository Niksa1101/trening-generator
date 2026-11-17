# T037 — Blocks II: complex kinds

**Phase:** 05 — Safety engine & schema freeze
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T020
**Covers:** TECH §4.2 (`blocks.ts`); Sistem 4, 5, 7.3 (MAXXING); PRD §3.2, F5.3; D69, D70

## What to build
The second half of the `blocks.ts` port: the complex kinds that T020 left as `TODO("T037")` stubs. Each is filled in its own `blocks/kinds/` file:
- `superset`;
- `kompleks`;
- `emom`;
- `kruzni`, including the circular EMOM with reps decreasing each round;
- `active_rest`;
- `th_bh`: holds such as `4 + 5s TH + 3 + 5s TH + 2`;
- `penalty`;
- the `abs` / `hiit` expansion hooks.

## Context for the agent
- Reuse T020's shared helpers (listed in its completion notes); don't duplicate them.
- After this ticket the dispatcher has no stubs left.
- Elbow restrictions on these kinds (no penalty or BH in L0/L1, EMOM interval) are T058; v2 caps are T039.

## Acceptance criteria
- [ ] Every `parity/blocks.json` vector for these kinds passes, with and without modifiers.
- [ ] No `TODO("T037")` remains; `expandBlock` covers every `BlockKind` (test).
- [ ] The rest of `blocks.test.ts` is ported and passes.
- [ ] Kover ≥ 90% for `blocks/`.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T037-blocks-complex-kinds
