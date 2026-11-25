# T082 — Test week flow: lock results → plan

**Phase:** 11 — Test week, training max, reminders, accessories
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T063, T078
**Covers:** PRD F2.2, F2.7, F2 PK, §5 (test week); DB §5.9 (`testing → training`); D102; AT07 (app)

## What to build
"Zaključaj rezultate", with one confirmation:
1. Lock the battery with key `lock:test_battery:{id}:v{version}`; observations become immutable.
2. Create the TM initial revisions.
3. Generate the plan (T078).
4. Move the cycle `testing → training` through the runner.

If anything fails, the battery stays unlocked and nothing is half-written. Afterwards, Danas switches to the training flow.

## Acceptance criteria
- [ ] Locking is idempotent; observations can't be changed after the lock (DB trigger and UI).
- [ ] AT07 in the app: 10 reps at RIR 2 in elbow mode → TM 10; the UI shows no PR.
- [ ] F2 PK: entering the Sistem 7.1 Letnji maxes (AZ 11, Z 45, …) gives a stored plan whose days match the golden days (no overlays active).
- [ ] A failure during generation leaves the battery unlocked and the cycle in `testing` (test).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-25, branch ticket/T082-test-week-lock-results-plan
