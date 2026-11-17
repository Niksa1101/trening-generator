# T033 — Data area: injury, recovery & specialization

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T006, T009
**Covers:** DB §3.7–3.9, §1.6, §5.5, §5.7; D93, D106

## What to build
The complete data area for these DB §3.7–3.9 tables, on T006's skeleton files: `injury_state`, `phase_decision`, `pain_log`, `safety_event`, `recovery_phase`, `specialization_target`, `accessory_progress`. It includes:
- all columns, converters and triggers;
- DAOs:
  - the active injury per region;
  - open phase decisions;
  - pain logs by date and moment (natural-key upsert);
  - unresolved safety events;
  - recovery phases per cycle, including the DB §5.7 overlap guard query;
  - active specialization targets;
  - open accessory proposals;
- mappers and Robolectric tests.

## Context for the agent
- Rules:
  - one active injury episode per region;
  - one open decision per injury state + phase kind;
  - `pain_location` is NOT NULL (`opste` for non-elbow regions) so the unique key works;
  - `safety_event` has no override columns;
  - `recovery_phase.merged_into_id` records merges;
  - a specialization priority change is a new row; the old one is deactivated and its history kept.
- Edit only T033-owned files; don't commit `schemas/` (D106).

## Acceptance criteria
- [ ] Every column and `check:` in DB §3.7–3.9 exists.
- [ ] A second active injury for the same region fails; the pain-log upsert is idempotent per natural key.
- [ ] The overlap guard query returns 0 after a merge and > 0 for two overlapping scheduled phases (test).
- [ ] Mapper round-trips; Robolectric tests.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T033-data-area-injury-recovery-specialization
