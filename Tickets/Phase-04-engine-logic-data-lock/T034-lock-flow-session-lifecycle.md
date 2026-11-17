# T034 — Lock flow & session lifecycle

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T016, T017, T019
**Covers:** PRD F1.1–F1.6, §9; TECH §5.2, §6.2, §6.3; D73, D74, D86, D104; AT31

## What to build
The lock gate above the NavHost (the slot from T016). Nothing with data is composed before unlock.
- **Phone without a screen lock** (`KeyguardManager.isDeviceSecure == false`): an instruction screen explains how to set one. No key is created (F1.4).
- **First start** offers two paths:
  - "Počni od nule": create the key through `BiometricPrompt` with a `CryptoObject` (`BIOMETRIC_STRONG or DEVICE_CREDENTIAL`), wrap it, and open an empty DB;
  - "Imam backup": create the key the same way, then hand off to the restore entry, which stays a placeholder route until T070.
- **Unlock:** `BiometricPrompt` + `CryptoObject` → unwrap → open the DB (T019) → create `SessionContainer` with DAOs and repositories.
- **`SessionManager`:**
  - opens and closes the session;
  - `acquire()` / `release()` for background work; on lock it waits up to 60 s, then cancels;
  - lock listeners (T084 hooks reminders here);
  - a deferral hook for an active training timer (used by T062).
- **Auto-lock:** `ProcessLifecycleOwner` `ON_STOP` stores `elapsedRealtime`; `ON_START` after the timeout locks. Timeout options per D104: immediately, 1, 5 or 15 min, default 5.
- **Lock** = close the DB, destroy `SessionContainer` and ViewModel state, show the lock screen. A manual "Zaključaj" action is exposed for Settings (T056).
- `SessionContainer` exposes the DAOs as they exist now. T043 makes the list complete.

## Context for the agent
- `MainActivity` is a `FragmentActivity` (T016). Biometric on the emulator: `adb -e emu finger touch 1`.
- Key invalidation and other open failures route to the `KljucNevazi` placeholder; the recovery flow itself is T070.
- No data or health text in the lock UI.

## Acceptance criteria
- [ ] AT31: after more time in the background than the timeout, the lock screen shows and no data composable exists (Robolectric with the fake clock, plus an instrumented check).
- [ ] The "immediately" option locks on every return; changing the timeout takes effect right away.
- [ ] Phone without a screen lock: instruction screen, no key created (test with a shadowed `KeyguardManager`).
- [ ] Instrumented on the emulator: first start "Počni od nule" → biometric → empty app; relaunch → unlock works.
- [ ] Locking destroys `SessionContainer` and clears ViewModels; `acquire()` delays the lock up to 60 s (test).
- [ ] Every `DbOpenFailure` has its own handling (review T091, D127): `NotAuthenticated`, `KeystoreUnavailable` and `KeyFileReadFailed` → try again (after 3 failures in a row offer `KljucNevazi`); `SchemaMismatch` → the TECH §7.7 screen ("ažuriraj aplikaciju", offer a manual backup), never "Počni od nule"; `KeyFileWriteFailed` → a message about free space and try again. Only `needsRecovery == true` failures go to `KljucNevazi`. Tested with a fake opener.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T034-lock-flow-session-lifecycle

_(filled in by the agent when done)_
