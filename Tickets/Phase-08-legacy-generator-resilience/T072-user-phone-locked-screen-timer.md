# T072 — Phone: rest timer on a locked screen (manual)

**Phase:** 08 — Legacy generator & resilience
**Status:** ready-for-user
**Run:** PARALLEL
**Owner:** user
**Blocked by:** T062
**Covers:** PRD F6.4, AT33; TECH §8.1–8.4

## What to build
A manual check on your phone that timers are on time when the screen is off or the app is in the background. Agents don't claim this ticket.

## Steps (for the user)
1. Install the latest build on the phone: the signed release as in T045 (`adb install -r …`), or debug with `.\gradlew.bat installDebug`.
2. Open a training day (test data is fine), check a set so the rest timer starts, then lock the phone.

## Checks
- [ ] The end-of-rest sound and vibration come on time (within about 1 s; use a stopwatch).
- [ ] It also works with the ringer set to silent.
- [ ] With music playing, the music gets quieter for the beep and doesn't stop.
- [ ] The lock-screen notification shows a countdown and no health data ("Trening u toku").
- [ ] An EMOM of 15+ minutes keeps the right rhythm with the screen off.
- [ ] If it's late or doesn't sound: note whether battery optimization is on for the app.

## Completion notes
_(the user, or an agent transcribing the user's report, writes results here; failures become new tickets)_
