# T055 — Timer screens, sound & vibration

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** in-progress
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
- [ ] Compose tests for the three screens, including "nisam stigao" recording the last completed level.
- [ ] Cue events trigger sound and vibration through fakes; the toggles are respected.
- [ ] Keep-screen-on is set only on the EMOM and beep screens (test).
- [ ] Ducking audio focus is requested and released (test with a shadowed `AudioManager`).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T055-timer-screens-sound-vibration

_(filled in by the agent when done)_
