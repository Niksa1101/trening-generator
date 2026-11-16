# T016 — App shell & navigation extension points

**Phase:** 03 — Contracts, catalog & shells
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T006, T007
**Covers:** TECH §3.2, §5.1, §5.2, §5.5, §6.5, §6.6, §8.5, §9.6; PRD F1.6, F22, F22.2; D80, D84, D86, D105

## What to build
A running app shell with every place later feature tickets plug into (prefactor, D105):
- `TreningApp` and an `AppContainer` holding:
  - `AppClock`: system zone, falling back to Europe/Belgrade when the zone is invalid or bare UTC; plus a fake clock for tests;
  - the DataStore preferences from T006;
  - the notification channels registry (`timer_ongoing` LOW, `timer_alert` HIGH, `reminders` DEFAULT);
  - empty slots for `KeyManager`, `SessionManager`, `TimerController` and `AlarmScheduler`;
- a placeholder `SessionContainer`, filled by T034;
- `MainActivity` (a `FragmentActivity`) with a gate slot **above** the NavHost, where T034 puts the lock screen;
- type-safe routes for **every** route in TECH §5.5, each showing a placeholder screen in its own `feature/<x>/` package:
  - the bottom bar (Danas, Plan, Napredak, Podešavanja, always with text);
  - a nested Wizard graph without the bottom bar;
  - placeholder routes for CheckIn/PostWorkout sheets, Trening, TestDan, Lakat, PrijaviProblem, Evaluacija and KljucNevazi;
- per-feature `strings_<feature>.xml` files plus `strings_common.xml`;
- a per-feature dependency factory pattern: each feature builds its own use cases from `SessionContainer`;
- `Logx`: a logging wrapper; in release builds R8 strips `Log.v/d/i`;
- `FLAG_SECURE` on the window and `setRecentsScreenshotEnabled(false)`, with a debug-only toggle `BuildConfig.SECURE_SCREENS`;
- a hardened manifest:
  - `allowBackup="false"`, `fullBackupContent="false"`;
  - `dataExtractionRules` excluding everything;
  - only `MainActivity` exported;
  - `INTERNET` removed.

## Context for the agent
- After this ticket, feature tickets replace their own placeholder screens and add files only in their own `feature/<x>/` package and `strings_<x>.xml` (README §5).
- If you know a route will need arguments (`PlanDay(date)`, `Trening(dayDate)`, `Evaluacija(cycleId)`…), declare them now so features don't have to edit the nav graph.
- No health data is ever logged (CLAUDE.md, TECH §6.6).

## Acceptance criteria
- [ ] A Robolectric navigation test reaches every TECH §5.5 route and finds its placeholder; bottom bar labels are always visible, including at `fontScale` 2.0.
- [ ] The window has `FLAG_SECURE` and recents screenshots are disabled (Robolectric check); the debug toggle is documented.
- [ ] Merged manifest: backup off, extraction rules exclude cloud and device transfer, no `INTERNET` / `ACCESS_NETWORK_STATE`, only `MainActivity` exported (`checkNoInternet` and Lint pass).
- [ ] `AppClock` tests with the fake clock, covering the Europe/Belgrade fallback.
- [ ] Notification channels are created idempotently on start with the TECH §8.5 importance levels.
- [ ] Each feature package has its route, placeholder screen, strings file and dependency factory stub; the pattern is documented in completion notes.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T016-app-shell-navigation

_(filled in by the agent when done)_
