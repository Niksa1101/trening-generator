# T074 — Week builder pipeline (buildWeek)

**Phase:** 09 — Week builder & onboarding
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T029, T038, T039, T040, T041, T049, T050, T068
**Covers:** PRD F21.1, F3.1, F3.2, F15, F19.2, F4.4; TECH §4.4 (`buildWeek`), §4.5, §4.6, §4.7, §10.4; D4, D85, D105; AT24, AT26, AT28

## What to build
`week/` `buildWeek`, replacing T009's stub: the full v2 pipeline for one microcycle (TECH §4.5 steps 3–11).
- **Step 3:** legacy template (T068), with `training_max[base]` as the base.
- **Step 4:** slot mapper v2 with day roles (T029).
- **Step 5:** injury constraints and substitutions (T038, T058).
- **Step 6:** specialization and maintenance (T049, T050).
- **Step 7:** planned, reactive and injury deload, and taper (T040).
- **Step 8:** budget and weekly progression limits (T041).
- **Steps 9–10:** final validator, then rounding and structure recheck at the fixed point (T039).
- **Step 11:** snapshot with `EngineStamp` and the ordered `Modification` list.

## Context for the agent
- Future weeks' L/P phases are still projected (2 weeks per phase, no jumps).
- Output metadata marks a TM base, so the UI never shows it as "% of real max" (F4.4).
- Golden templates run without overlays (TECH §4.5). With no overlay active, `buildWeek` must reproduce the legacy golden output exactly.
- Readiness (day level) is not part of `buildWeek`; it runs later per day (T047, T071).
- v2 `inputsHash` comes from T009.

## Acceptance criteria
- [ ] AT24: with no overlays active, the output equals the legacy golden days for Letnji, Beast and Zimski.
- [ ] AT26: the same input, version and date give the same result, reason codes and `Modification` order (property).
- [ ] AT28 end to end: no forbidden movement survives in ABS/HIIT, active rest, superset or accessories.
- [ ] Property tests (TECH §10.4): no item above its cap; modifiers never increase a dose; zero doses dropped; valid structure.
- [ ] A full cycle (all weeks) builds in < 2 s in a JVM benchmark test (result in completion notes).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-23, branch ticket/T074-week-builder-pipeline

_(filled in by the agent when done)_
