# T031 — Data area: macrocycle, cycle, tests & training max

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T006, T009
**Covers:** DB §3.2–3.4, §1.6, §5.6, §5.8, §5.9; D93, D97, D106; AT14 (query)

## What to build
The complete data area for these DB §3.2–3.4 tables, on T006's skeleton files: `macrocycle`, `macrocycle_revision`, `cycle`, `test_battery`, `test_observation`, `training_max_revision`.

For each table:
- all columns, enum converters and triggers;
- DAOs with the area's core queries: the active macrocycle and cycle, a battery with its observations, the current TM per base, open proposals, and DB §5.6 (next cycle's initial battery);
- mappers;
- Robolectric tests.

## Context for the agent
- Rules:
  - markers: one active macrocycle, one active cycle, `plan_marker` per macrocycle + sequence number, one open TM revision per base;
  - `version` columns for optimistic concurrency;
  - the full `cycle_status` set (D93);
  - `cycle.macrocycle_id` is NOT NULL (D97).
- `test_observation` is immutable once its battery is `locked` (`imm_test_observation_locked`); later corrections go through a TM revision. A retest battery is the next cycle's initial battery (`cycle.initial_battery_id`), never copied.
- Edit only T031-owned files; don't commit `schemas/` (D106).

## Acceptance criteria
- [ ] Every column and `check:` in DB §3.2–3.4 exists.
- [ ] Marker uniqueness is enforced (a second active cycle fails); the marker matches the status (trigger).
- [ ] Editing an observation after its battery is locked aborts.
- [ ] The DB §5.6 query returns the retest observations for the next cycle.
- [ ] Mapper round-trips; Robolectric tests.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T031-data-macrocycle-cycle-tests

_(filled in by the agent when done)_
