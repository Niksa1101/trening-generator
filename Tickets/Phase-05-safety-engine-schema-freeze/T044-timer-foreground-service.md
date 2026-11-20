# T044 — Timer foreground service & notifications

**Phase:** 05 — Safety engine & schema freeze
**Status:** done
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
- [x] Instrumented on the emulator (emulator lock):
  - the service keeps counting with the screen locked;
  - `ACTION_FIRE` fires once per `eventId`;
  - state is restored after `am kill`;
  - the notification shows no health data.
- [x] JVM/Robolectric tests for `TimerController`: start, pause, +15 s, skip, stop after 15 min idle.
- [x] The merged manifest has exactly the permissions this needs, and passes Lint security checks.
- [x] The ongoing and alert notifications are built with `NotificationCompat.Builder.privateWithPublicVersion("Trening u toku")` (T091, D131; it needs a small icon, which T044 adds); a test checks the public version contains no health data.
- [x] Definition of done (README §4).

## Completion notes
`AppContainer.timerController` exposes timer state and the foreground-session API. T062 connects that API to the training lifecycle. T055 provides sound and vibration and T075 requests notification permission. The service keeps state in DataStore, uses an exact elapsed-time alarm as a fallback, and consumes an event in persistent storage before raising the end alert. See D168.

`TimerControllerTest`, `TimerAlarmPersistenceTest`, and `TimerNotificationsTest` cover controls, the idle timeout, persistence, event deduplication, and notification privacy. `TimerServiceInstrumentedTest` checks the merged manifest and confirms that the countdown runs with the screen off and dispatches the end event only once.

The separate two-part process-death check passed on `Pixel_9_Pro_XL`. `am kill` left the active foreground service running. A signal to the debug app's PID exercised real process death. The verification started in a new PID and restored the original monotonic deadline from DataStore.

Verification from `android/`: `.\gradlew.bat preCommit :app:connectedDebugAndroidTest`. The process-death test uses the `timerDeathPhase` instrumentation argument and runs separately from that suite.
