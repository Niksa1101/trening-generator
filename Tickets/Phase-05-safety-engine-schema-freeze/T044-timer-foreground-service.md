# T044 — Timer foreground service & notifications

**Phase:** 05 — Safety engine & schema freeze
**Status:** ready-for-agent
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T034, T035
**Covers:** PRD F6.4, F1.6; TECH §8.1–8.3, §8.5, §8.7, §6.6; D76, D88; AT33 (device part in T072)

## What to build
`timer/service/` `TimerService` (`foregroundServiceType="specialUse"`, subtype `workout_interval_timer`).
- **Lifecycle:** started from the foreground when training starts; stops at session end or after 15 minutes with no active timer.
- **Ongoing notification** (`timer_ongoing`):
  - countdown with `setUsesChronometer(true)`, `setChronometerCountDown(true)`, `setWhen(endWall)`;
  - actions "+15 s", "Preskoči" and "Pauza", handled in the service without opening the app;
  - `VISIBILITY_PRIVATE` with a public version "Trening u toku".
- **Accuracy:**
  - `PARTIAL_WAKE_LOCK` only while counting, with a timeout of remaining time + 30 s;
  - a backup exact alarm (`setExactAndAllowWhileIdle`, `ELAPSED_REALTIME_WAKEUP`, `USE_EXACT_ALARM`) → `ACTION_FIRE(eventId)`, idempotent per `eventId`.
- **State:** saved in DataStore (T006 key) and restored after process death.
- **End alert:** a `timer_alert` notification when the screen is off.
- **`TimerController`** in `AppContainer`, exposing a state `Flow`.
- **Sound and vibration hooks:** interfaces only; T055 implements them.

## Context for the agent
- The timer logic (T035) computes everything; the service only drives it with real clocks.
- Notification text never contains health data (TECH §6.6).
- Permissions per TECH §8.7: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`, `WAKE_LOCK`, `USE_EXACT_ALARM`. The service and receivers are `exported="false"`; `PendingIntent`s are `FLAG_IMMUTABLE` and explicit.

## Acceptance criteria
- [ ] Instrumented on the emulator (emulator lock):
  - the service keeps counting with the screen locked;
  - `ACTION_FIRE` fires once per `eventId`;
  - state is restored after `am kill`;
  - the notification shows no health data.
- [ ] JVM/Robolectric tests for `TimerController`: start, pause, +15 s, skip, stop after 15 min idle.
- [ ] The merged manifest has exactly the permissions this needs, and passes Lint security checks.
- [ ] The ongoing and alert notifications are built with `NotificationCompat.Builder.privateWithPublicVersion("Trening u toku")` (T091, D131; it needs a small icon, which T044 adds); a test checks the public version contains no health data.
- [ ] Definition of done (README §4).

## Completion notes
_(filled in by the agent when done)_
