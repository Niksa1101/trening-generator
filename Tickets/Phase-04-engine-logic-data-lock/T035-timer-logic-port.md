# T035 — Timer logic port

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T004, T016
**Covers:** PRD F6.1–F6.3, F2.3; TECH §8.2, §3.3 (`components/timer/*` → `:app` `timer/logic/`); D70

## What to build
Pure Kotlin in `:app` `timer/logic/`, ported from `web/src/components/timer/{clock,rest,timer-store}.ts`:
- **Clock:** state computed from a monotonic clock with `now` as a parameter (`endElapsed = startElapsed + durationMs + pausedMs`); pause, resume, +15 s and skip.
- **Rest kinds:** "Do Xs" counts down to X; "min" counts up; "5s po pon." derives the time from the rep count.
- **`afterSet`:** TH/BH hold timing, penalty sets with no timer, and the circular EMOM rotation with reps decreasing each round (D70).
- **EMOM:** interval and rounds, start-of-interval and 3-2-1 cue events.
- **Beep test protocol:** intervals Z 60 s, S 30 s, P 45 s; level n requires n reps; "nisam stigao" ends the test and records the last completed level.
- **Persistence:** a serializable timer state, plus recovery from the wall clock (`startWall`) after a reboot resets `elapsedRealtime`.

## Context for the agent
- No Android classes: plain JVM tests. The service (T044) and screens (T055) consume this.
- Port the tests from `web/tests/timer/`.

## Acceptance criteria
- [ ] The ported `web/tests/timer` tests pass.
- [ ] Cue events (3-2-1, start of minute, end, beep levels) are deterministic for a given `now` sequence.
- [ ] State restore works both from `startElapsed` and from `startWall` after a simulated reboot.
- [ ] Editing a set result doesn't reset a running rest (logic-level test).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T035-timer-logic-port
