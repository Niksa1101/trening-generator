# T081 — Training settings with consequence preview

**Phase:** 10 — Plan generation & injury flows
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T056, T059, T074
**Covers:** PRD F11 (Trening, Napredno), F13.3 ("Imam ograničenja" without the whole wizard), F9 (text), F7.4; TECH §4.8 (`RuleOverrides`), §5.5 (`Raspored`, `Oprema`, `Prioriteti`); D104

## What to build
The training settings screens, filling T056's placeholders:
- **Raspored:** applies to the **next** cycle; the active cycle keeps its snapshot.
- **Oprema** and **Prioriteti.**
- **Trenutno stanje i ograničenja:** reachable directly, without repeating the wizard.
- **Tolerisana doza:** in elbow mode it applies at the next recompute.
- **Rehab/prehab:** on/off and the editable text.
- **Napredno:**
  - heuristic thresholds as `RuleOverrides`, within their ranges; hard-stop rules have no setting (AT11);
  - a toggle for showing formulas.

Every change that affects future items shows a **consequence preview**, then creates a revision proposal with one confirmation (T059).

## Acceptance criteria
- [ ] Out-of-range overrides are rejected; there is no hard-stop setting.
- [ ] A schedule change doesn't touch the active cycle's days (test).
- [ ] Preview → confirm → revision for equipment, restrictions and tolerated dose (tests).
- [ ] Rehab text edits show up on future days.
- [ ] Works at `fontScale` 2.0.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-24, branch ticket/T081-training-settings
