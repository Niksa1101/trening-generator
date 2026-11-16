# T013 — Template: Beast

**Phase:** 03 — Contracts, catalog & shells
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T004
**Covers:** Sistem 7.2; TECH §4.2 (`templates/beast.ts`); PRD §3, F3.4 (slot table)

## What to build
The Beast template (`beast_v1`, 7 development weeks) as data, filling T004's placeholder object. It includes the week 2–3 structure (D8-, D10- and D12-type days) and the week 4+ structure (Days 1, 3, 4, 6), with the per-template slot priority list from F3.4.

## Context for the agent
- Port from `web/src/lib/engine/templates/beast.ts` without changing values; fill only your own file (D105).
- BUR-dependent items keep their TS form; the fallback logic is in bases (T011).

## Acceptance criteria
- [ ] Serialized Beast equals `parity/templates/beast*.json`.
- [ ] The registry returns it for `beast_v1`.
- [ ] `weeks` / `days` are a `val` or `by lazy`, never a getter that rebuilds the template on every call (review T090).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T013-template-beast

_(filled in by the agent when done)_
