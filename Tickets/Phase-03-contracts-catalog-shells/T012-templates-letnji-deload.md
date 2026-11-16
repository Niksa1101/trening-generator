# T012 — Templates: Letnji & deload

**Phase:** 03 — Contracts, catalog & shells
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T004
**Covers:** Sistem 7.1, 9.2–9.4; TECH §4.2 (`templates/letnji.ts`, `templates/deload.ts`); PRD §3, F3.3

## What to build
The Letnji template (`letnji_v1`, 6 development weeks) and the deload templates, as data, filling the placeholder objects T004 registered.

## Context for the agent
- Templates are data (`val` lists of `TemplateDay`/`BlockSpec`); the block logic is shared and comes in T020/T037. Port from `web/src/lib/engine/templates/{letnji,deload}.ts` without changing values.
- Fill only your own template files; don't edit the registry (D105).
- Numbers come from percentages and bases, never fixed reps from the source data (PRD F14.1).

## Acceptance criteria
- [ ] Serialized Letnji equals `parity/templates/letnji*.json`; deload equals its fixture.
- [ ] The registry returns them for their template ids.
- [ ] `weeks` / `days` are a `val` or `by lazy`, never a getter that rebuilds the template on every call (review T090).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T012-templates-letnji-deload

_(filled in by the agent when done)_
