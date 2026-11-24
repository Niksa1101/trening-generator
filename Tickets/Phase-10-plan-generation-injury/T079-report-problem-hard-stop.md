# T079 — Report problem & hard stop flow

**Phase:** 10 — Plan generation & injury flows
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T038, T054, T059, T074
**Covers:** PRD F7.1, F17, F22.1, F13.3 ("Imam ograničenja / nije mi dobro"), §1.4; DB §5.5; TECH §5.4 (safety); AT04, AT11, AT23

## What to build
`PrijaviProblem`, reachable from Danas, Trening and every timer screen.

**Symptom checklist** (the hard-stop list):
- any hard-stop symptom → a `safety_event` and an immediate stop;
- the urgent-care text appears where it applies;
- there is **no override** button.

**"Imam bol / ograničenje":**
- runs `evaluateInjury` (T038);
- turns elbow mode on, or tightens it, **immediately** (L0/P0 or a safe carry-over, shown to the user), with the disclaimer.

**In-progress session:**
- affected items get `cancelled_from_set` = the first unchecked set and `cancel_reason_code = injury_activated`;
- a `stop_remaining` adjustment is written;
- checked sets stay.

**Future days** are recomputed with `buildWeek` and written as a **safety revision confirmed immediately** (T059 safety path) from `effective_from`. Past days, set logs and tests are untouched.

Everything works offline and is idempotent (repeat tap, process death).

## Acceptance criteria
- [ ] AT04: an injury on an active training → affected sets stop; restrictions apply; earlier sets are kept.
- [ ] AT11: no UI path overrides a hard stop (Compose test searches for one).
- [ ] AT23: a double tap or a killed process during the stop creates no duplicates or half-written state; logs are kept.
- [ ] Past days are unchanged after the safety revision (test).
- [ ] Reachable in one tap from Danas, Trening and the timer screens.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-24, branch ticket/T079-report-problem
