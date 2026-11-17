# T020 — Blocks I: dispatcher, shared expansion & simple kinds

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T010, T011
**Covers:** TECH §4.2 (`blocks.ts`); Sistem 4, 5; PRD F3.2; D105

## What to build
`blocks/Blocks.kt`, the first half of the `web/src/lib/engine/blocks.ts` port (1066 lines):
- `expandBlock` / `expandBlocks`, with an exhaustive dispatcher over every `BlockKind`;
- shared expansion helpers and `BlockModifiers` application;
- the simple kinds, each in its own file under `blocks/kinds/`: `ravne`, `top_backoff`, `silazne`, `piramida_silazna`, `piramida_puna`, `lestvica`, `talas`, `tempo`, `myo`, `jr`, `ladder`, `tekst`, `test`.

## Context for the agent
- The complex kinds (`superset`, `kompleks`, `emom`, `kruzni`, `active_rest`, `th_bh`, `penalty`, `abs`, `hiit`) are routed to per-kind files that contain `TODO("T037")` stubs. T037 fills only those files.
- Keep every shared helper the complex kinds will need in this ticket's files, and list them in completion notes for T037.
- Rounding here is legacy `ceil` (D4); v2 floor/caps belong to the validator (T039).

## Acceptance criteria
- [ ] Every `parity/blocks.json` vector for the simple kinds passes, with and without modifiers.
- [ ] The dispatcher handles every `BlockKind` value (exhaustive `when`); complex kinds throw `NotImplementedError("T037")` (tested).
- [ ] The relevant parts of `blocks.test.ts` are ported and pass.
- [ ] Kover ≥ 90% for the implemented files.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T020-blocks-dispatcher-simple-kinds
