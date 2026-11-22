# T066 — Napredak (progress)

**Phase:** 07 — Elbow policy & daily screens
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T052, T054
**Covers:** PRD F22 (Napredak), F5.4, F16.3, F19.1, F20.4; AT22

## What to build
The Napredak tab, filling T016's placeholder:
- test results by movement and protocol; beep level by interval;
- training max shown separately from test results;
- pain and tolerated-load trend;
- weekly volume and density per family (pull / push / legs), shown as baseline, adjusted and actual;
- accessory kg / reps / RIR trends;
- weeks per priority.

## Context for the agent
- Different protocols are never summed into one PR, and an estimate is never shown as a record.
- An intentionally reduced session isn't shown as a failure (F5.4, F16.3).
- Progress and stagnation are shown only for comparable data; no predicted healing dates.

## Acceptance criteria
- [ ] AT22: planned and adjusted doses differ → the stats show baseline, adjusted and actual, and the correction isn't counted as a failure.
- [ ] No PR is derived from an estimated value (test).
- [ ] Fixture-based tests; works at `fontScale` 2.0; colours always come with text.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-22, branch ticket/T066-napredak

_(filled in by the agent when done)_
