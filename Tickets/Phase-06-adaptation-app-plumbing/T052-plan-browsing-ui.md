# T052 — Plan browsing UI: week, day, item & formula

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T018, T034, T036, T043
**Covers:** PRD F4.2–F4.5, F3.7, F22 (Plan); TECH §5.5 (`PlanCycle`, `PlanWeek`, `PlanDay`); AT22 (display part)

## What to build
The Plan screens, filling T016's placeholders:
- **PlanCycle:** a cycle overview with its weeks.
- **PlanWeek:** 7 days, each with its status (planned / adjusted / completed / partial / skipped) and labels for block, day role and L/P phase.
- **PlanDay:** blocks and items with notation (T036), rest type and timer hint.
- **Item sheet:**
  - the formula, saying "TM" when the base is a training max;
  - the band label and the substitution text;
  - every modification with its reason and before → after dose.
- **Three levels:** the screens show baseline, adjusted and actual separately.

## Context for the agent
- Everything is read from the stored snapshot. Opening a screen never generates a plan (F3.7, F4 PK).
- Add read queries in your own DAO additions or a read-model class (README §5).
- The macrocycle timeline is T067. This ticket starts at the cycle level, and the Plan tab shows the active cycle until T067 lands.

## Acceptance criteria
- [x] Robolectric UI tests with fixture rows, including MAXXING notation (TH/BH, penalty, circular EMOM), substitutions and modifications.
- [x] Opening any plan screen never calls the engine (a fake engine asserts zero calls).
- [x] Baseline, adjusted and actual are shown separately (AT22 display).
- [x] Works at `fontScale` 2.0 with no horizontal scroll at 360dp; TalkBack descriptions on items and statuses.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-20, branch ticket/T052-plan-browsing-ui
- PlanCycle, PlanWeek and PlanDay read cycle, week and day snapshots through PlanRepository. Baseline, adjusted and actual doses have separate sections. The item sheet shows notation, TM, band, substitutions and adjustment reasons.
- PlanBrowseTest exercises persisted MAXXING formulas, an invalid engine template version, a 360dp layout at fontScale 2, and accessible status semantics. AppNavigationTest checks route integration. The suite checks that stored versions and sessions are untouched and the read path has no engine dependency (D174).
- The macrocycle timeline remains the T067 entry point.
