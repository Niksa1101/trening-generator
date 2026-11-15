# T089 — Phone: full cycle walkthrough & airplane mode (manual)

**Phase:** 12 — Cycle closure & release
**Status:** ready-for-user
**Run:** PARALLEL
**Owner:** user
**Blocked by:** T088
**Covers:** PRD §2, §5, §26, F12 PK ("radi kompletno u režimu rada u avionu"), AT29–AT34

## What to build
Your acceptance run on the real phone with the first real release. Agents don't claim this ticket. From here on the app holds your real data, so the weekly backup must be set up.

## Steps (for the user)
1. Install the release from T088: `.\gradlew.bat assembleRelease`, then `adb install -r app\build\outputs\apk\release\app-release.apk`. If earlier test installs used a different signature, uninstall them first; that deletes the test data.
2. Turn on airplane mode and keep it on during the checks below, except for the Drive upload.

## Checks
- [ ] Unlock → wizard (goals, state, schedule, horizon) → proposal → backup folder and password.
- [ ] Test week: enter results, lock them → the plan appears; Danas always offers one clear next step.
- [ ] A few training days: one-tap sets, the rest timer on a locked screen, check-in before, a short entry after.
- [ ] In elbow mode: the morning pain entry; "Prijavi problem" stops affected sets immediately (then resolve it).
- [ ] Danas feels instant after unlock (< 1 s).
- [ ] The backup shows up in Drive after turning airplane mode off; the status in Settings is correct.
- [ ] Anything confusing, slow or wrong: write it below so new tickets can be made.

## Completion notes
_(the user, or an agent transcribing the user's report, writes results here; failures become new tickets)_
