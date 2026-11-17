# T021 — Legacy test week generation

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T010, T011, T015
**Covers:** PRD F2.1, F2.6, F3.3 (burpee test); Sistem 2.2–2.4, 13.3; TECH §4.2 (`templates/test-week.ts`, `generateTestWeek` in `generate.ts`)

## What to build
The test week template and `generateTestWeek` in `legacy/`, replacing T009's stub in its package file:
- the full test week per Sistem 2.2: tests on days 1–6, day 7 rest;
- the elbow variant: pulls tested submaximally with RIR; no AZ, Zs, Ns, P, Ps, beep Z or beep P; tests only on allowed upper slots; never two pull days in a row.

## Context for the agent
- This is the legacy output: reproduce TS 1.1.0 exactly, even where PRD v2 says something else (e.g. D12). The v2 observed/estimated/TM rules are T028.
- Write shared pieces of `generate.ts` (calendar building, etc.) as reusable functions in `legacy/`; T068 builds on them. List them in completion notes.
- Fill the test-week placeholder from T004; don't edit the registry.

## Acceptance criteria
- [ ] Every `parity/testweek-*.json` case gives an identical output and `inputsHash` (harness from T005).
- [ ] The elbow variant excludes the listed tests and never schedules pulls on consecutive days (tests).
- [ ] The ported `test-week.test.ts` passes.
- [ ] `weeks` / `days` of the test-week source are a `val` or `by lazy`, never a getter that rebuilds the template on every call (review T090).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T021-legacy-test-week-generation
