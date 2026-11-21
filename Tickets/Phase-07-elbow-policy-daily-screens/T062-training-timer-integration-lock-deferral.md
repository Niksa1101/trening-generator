# T062 — Training ↔ timer integration & lock deferral

**Phase:** 07 — Elbow policy & daily screens
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T054, T055
**Covers:** PRD F6.1, F6.5, F22 (Trening); TECH §6.2 (lock exception), §8.1, §8.2; AT33 (emulator part)

## What to build
The training screen and the timer working together:
- Checking a set starts the planned rest automatically. Editing the result doesn't reset the running timer (F22).
- EMOM and beep blocks open their timer screens.
- The safety stop is reachable from every timer screen (F6.5).
- The timer service starts with the training session and stops when it ends.
- Notification actions (+15 s, Preskoči, Pauza) update the screen state.
- While the timer service runs, auto-lock waits until the session ends, for at most 3 hours, through the T034 deferral hook. Normal locking resumes afterwards.

## Acceptance criteria
- [ ] Compose/Robolectric: a set check starts the rest; editing the actual reps doesn't reset it.
- [ ] Lock deferral test with the fake clock: no lock while the timer runs; lock after 3 hours at most and after the session ends.
- [ ] The safety stop button is present on the rest, EMOM and beep screens.
- [ ] Instrumented on the emulator: check a set → the rest notification counts down with the screen off (emulator lock).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T062-training-timer-integration

_(filled in by the agent when done)_
