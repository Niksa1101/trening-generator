# T035 — Timer logic port

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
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
- [x] The ported `web/tests/timer` tests pass.
- [x] Cue events (3-2-1, start of minute, end, beep levels) are deterministic for a given `now` sequence.
- [x] State restore works both from `startElapsed` and from `startWall` after a simulated reboot.
- [x] Editing a set result doesn't reset a running rest (logic-level test).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T035-timer-logic-port

**Built (`android/app/src/main/kotlin/dev/trening/app/timer/logic/`, package `dev.trening.app.timer.logic`):**
- `TimerClock.kt`: `Moment`, `ClockMode` (Countdown/Stopwatch/Interval), `TimerClock`, `clockState`, `pauseClock`/`resumeClock`/`extendClock`/`skipClock`, `countdownEndElapsed`, `elapsedWasReset`/`restoreClock` (reboot recovery via `startWall`), `upcomingCues` (3-2-1, interval start, end), `formatClock`.
- `Rest.kt`: `RestBlock`/`RestItem`, `restPlan` (fiksna, do, min, po pon., active rest), `afterSet` (TH/BH hold, penalty none), `holdsOf`, `restNote`, `groupOf`, EMOM (`emomIntervals`, circuit/rotate, `emomProgressLabel`).
- `BeepTest.kt`: intervals Z 60 / S 30 / P 45 s, `level`, `result`, `resultAt` ("nisam stigao").
- `ActiveTimer.kt`: serializable `RestTimerState`/`EmomTimerState`, `ActiveTimerCodec` (`encode`, `decode`, `restore(text, now)`), `isStale`.
- `TimerFlow.kt`: `onSetChecked`, `onSetEdited` (never resets a running timer), `restTimerFrom`, `startEmom`.

**Extension points:** T044 (service) persists `ActiveTimerCodec.encode` in DataStore and calls `restore(text, Moment(elapsedRealtime, currentTimeMillis))`, schedules alarm at `countdownEndElapsed`, plays `upcomingCues`. T055 (screens) builds `RestBlock` from `plan_block` rows and calls `onSetChecked`/`onSetEdited`/`startEmom`.

**Decisions:** D157-app (this ticket, see DECISIONS.md).

**Deviations:** TS used one wall clock; here two clocks (monotonic + wall) per TECH 8.2. Beep codes use engine `TestCode`. Staleness ignores paused time. `restPlan` takes `setIndex/reps/manual` as plain parameters instead of an options object.

**Follow-ups:** T044 must decide the `id` generation for timers (logic takes it as a parameter) and map `plan_block` rows to `RestBlock`. No new ticket needed.

**How to verify (from `android/`):** `./gradlew :app:testDebugUnitTest --tests 'dev.trening.app.timer.*'` (56 tests: `TimerClockTest`, `RestTest`, `EmomTest`, `BeepTestTest`, `AfterSetTest`, `RestoreTest`), then `./gradlew preCommit`.
