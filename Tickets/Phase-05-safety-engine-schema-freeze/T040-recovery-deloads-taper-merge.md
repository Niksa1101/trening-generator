# T040 — Recovery: deloads, taper & merge

**Phase:** 05 — Safety engine & schema freeze
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009, T022
**Covers:** PRD F18.1, F7.10, F7.11, §4 D6, F3.3; TECH §4.5 step 7; DB §5.7; AT06, AT20

## What to build
`recovery/`, the modifiers for transition and recovery weeks:
- **Planned deload:** 30–50% less volume than the last representative week the user actually tolerated (never computed from an extreme unexecuted plan). No failure, penalty, myo or aggressive pyramids, and no density progression.
- **Taper:** lower total volume; tolerated specific movements and quality stay; no failure or hard intervals. Deload or postponement wins when injury or recovery don't allow a taper.
- **Elbow deload** (D6, F7.10):
  - an extra week after every 3 development weeks;
  - the modifier is the strictest of the current L/P phase, the tolerated dose and the L1 cap; L0 never gets the L1 dose;
  - the real phase doesn't change; the template pauses.
- **Reactive deload and pause:** the template index stops; on return, repeat the previous tolerable week or a modified next week; no make-up volume.
- **Merging overlapping phases:** one phase, with the strictest cap per dimension (DB §5.7).

## Context for the agent
- Sistem 9.2–9.5 deload and retest values from the legacy templates are the baseline. These rules are extra limits on top, not a replacement (F18.1).
- When a reactive deload starts is decided by readiness trends (T047) and the app (T076). This ticket only shapes the week.

## Acceptance criteria
- [ ] AT06: L0 + planned elbow deload never applies the L1 dose.
- [ ] AT20: an extra deload overlapping the final deload → one merged restrictive phase, no doubling.
- [ ] A merged or deload phase never raises the load (property test).
- [ ] Template index pause and resume are correct; no make-up after a pause.
- [ ] Deterministic; Kover ≥ 90%.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T040-recovery-deloads-taper-merge
