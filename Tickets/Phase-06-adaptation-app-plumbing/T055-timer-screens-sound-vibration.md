# T055 — Timer screens, sound & vibration

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T018, T044
**Covers:** PRD F6.1–F6.4, F2.3, F11 (Zvuk i vibracija); TECH §8.3 (keep screen on), §8.4

## What to build
**Screens:**
- the rest timer sheet;
- the EMOM screen: interval, rounds, the current exercise or pair, 3-2-1 cues;
- the beep test screen: current level, "nisam stigao".

All of them use `TgTimerDisplay`.

**Sound:**
- `SoundPool` with short OGG beeps (`beep_short`, `beep_long`, `beep_triple`) in `res/raw`, preloaded;
- `AudioAttributes.USAGE_ALARM` by default, with a setting to use `USAGE_ASSISTANCE_SONIFICATION`;
- audio focus `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`, so music is ducked, not stopped;
- `ToneGenerator` fallback if SoundPool fails.

**Vibration:** a waveform with `VibrationAttributes` `USAGE_ALARM`, so it works on a locked screen.

**Toggles:** sound and vibration have separate settings (T006 DataStore keys). `FLAG_KEEP_SCREEN_ON` applies only on the EMOM and beep screens (setting, default on).

**Wiring:** these implement T044's sound and vibration interfaces.

## Context for the agent
- Generate the beep OGG files yourself (a simple sine tone) so there's no licensing issue; record how you made them.
- Live region is `Polite` for timer events only (TECH §9.5).

## Acceptance criteria
- [x] Compose tests for the three screens, including "nisam stigao" recording the last completed level.
- [x] Cue events trigger sound and vibration through fakes; the toggles are respected.
- [x] Keep-screen-on is set only on the EMOM and beep screens (test).
- [x] Ducking audio focus is requested and released (test with a shadowed `AudioManager`).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T055-timer-screens-sound-vibration

**Built (all in `android/app`, package `dev.trening.app.timer`):**
- `sound/`: `AlarmTimerSound` (implements T044's `TimerSound`: SoundPool per usage, preloaded; `ToneGenerator` fallback; `DuckingAudioFocus` with `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`, held 1.5 s after the last cue), `WaveformTimerVibration` (implements `TimerVibration`, `VibrationAttributes` `USAGE_ALARM`), `CuePatterns` (`CueTone` -> `Beep` and vibration waveform), `SignalSettings`/`PreferenceSignalSettings` (synchronous reads of the sound, vibration and usage toggles).
- `ui/`: `RestTimerSheet` (TgSheet), `EmomTimerScreen`, `BeepTestScreen`, `KeepScreenOn`, pure mappers in `TimerUiModels.kt` (`restTimerUi`, `emomTimerUi`, `beepTestUi`, `spokenDuration` with Serbian plurals), and `Connected*` variants bound to `AppContainer.timerController`.
- `res/raw/beep_short|beep_long|beep_triple.ogg`, generated with `ffmpeg` sine tones (`android/app/tools/generate-beeps.sh`, no licensing). Strings in `res/values/strings_timer_ui.xml`. `VIBRATE` permission added.
- `AppContainer.timerSound` / `timerVibration` are now lazy production implementations (constructor params became nullable overrides, so tests and `TimerServiceInstrumentedTest` that pass fakes still compile). New `AppContainer.signalSettings`.
- `:data`: new DataStore key `sound_usage_alarm` (`AppPreferences.soundUsageAlarm` / `setSoundUsageAlarm`, default `true`, in `ALL` and `BACKED_UP`).
- `BeepTimerState` is a third `ActiveTimer` (clock from `BeepTest.clock`); `TimerController.stopTimer(eventId?)` clears the timer but keeps the foreground session.

**Extension points for the next tickets:**
- T062 (training timers): start a rest timer with `controller.start(restTimerFrom(...))`, show `ConnectedRestTimerSheet(app, onDismiss, onSafetyStop)`; start an EMOM with `startEmom(...)` and show `ConnectedEmomTimerScreen(app, onCheckInterval = { timer, index -> recordSet ... }, onStop)`. T054's feature files were not touched.
- Test day / beep test screen: start with `BeepTimerState(id, dayId, title, BeepTest.clock(code, now, delayMs = 10_000), code)` via `controller.start`, show `ConnectedBeepTestScreen(app, onResult = { timer, completedLevel -> ... })` (it stops the timer first). A 10 s `delayMs` gives the 3-2-1 preparation.
- T056 (Settings): add the switch for `AppPreferences.soundUsageAlarm` (alarm vs interface sound); sound, vibration and keep-screen toggles already exist.

**Decisions:** D176-app "zvuk, vibracija i ekrani tajmera (T055)": tone mapping (`TICK` short, `START` long, `END` triple, a deviation from TECH 8.4 wording that was needed to tell three cue kinds apart), focus hold, settings key, ffmpeg tones, `BeepTimerState`, `stopTimer`, screens are DB-agnostic, optional safety stop callback.

**Deviations / notes:**
- The three screens are composables with `Connected*` wrappers, not nav routes: hosting belongs to T062 and the test-day screen (T016 only had `Trening` and test routes as placeholders).
- No instrumented test: the ticket does not ask for one. Real audio, ducking on a device, vibration on the locked screen and TalkBack speech of the live region need a manual check on the phone (T045-style); the SoundPool/ToneGenerator path only has a Robolectric smoke test.
- The "cue events trigger sound and vibration through fakes" criterion is covered at the `AlarmTimerSound` / `WaveformTimerVibration` level (fake player and vibration output, fake settings); `TimerService` (T044) already routes cues to those interfaces.
- Room schema is untouched (only a DataStore key was added).

**Follow-ups:** T056 switch for `soundUsageAlarm`; T062 and the test-day ticket must host the `Connected*` screens; T053 backup preferences should include `sound_usage_alarm` (already in `PreferenceKeys.BACKED_UP`).

**How to verify (from `android/`):** `./gradlew preCommit`; `./gradlew :app:testDebugUnitTest --tests "dev.trening.app.timer.*"`. Tests: `timer/ui/TimerScreensTest` (three screens, "Nisam stigao" level, keep-screen-on only on EMOM/beep, fontScale 2.0, live region), `TimerUiModelsTest`, `timer/sound/AlarmTimerSoundTest` (shadowed `AudioManager`: ducking requested and abandoned, toggles, usage switch, fallback), `WaveformTimerVibrationTest`, `CuePatternsTest`, `timer/service/TimerStopAndBeepTest`, `data` `AppPreferencesTest`.
