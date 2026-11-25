# T083 — Training max revisions (manual & trend)

**Phase:** 11 — Test week, training max, reminders, accessories
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T028, T059, T076, T078
**Covers:** PRD F19.3, F16.3; DB §5.8; AT21

## What to build
Training max changes during a cycle.

**Engine side**, in `trainingmax/` (its own file):
- from several comparable sessions (RIR, pain, readiness), propose a TM revision;
- an increase is at most +5%, or +1 rep only if no other cap is broken, per approved revision and within the weekly budget;
- decreases as needed;
- never from one record set, and never right after an intentional deload.

**Manual change:** an entry point from Napredak or the plan item sheet.

**One command** (DB §5.8): TM `confirmed` + plan revision `confirmed` in the same transaction, with `plan_version_training_max` linked. Old tests, old TM rows, executed sets and the baseline stay unchanged.

## Acceptance criteria
- [ ] AT21: changing the TM recomputes future items; previous tests and executed work stay the same.
- [ ] The +5% / +1 cap is enforced; no proposal comes from a single record set or a deload week (tests).
- [ ] Proposals appear as "Potvrdi promenu" on Danas, with their reason.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-25, branch ticket/T083-training-max-revisions
