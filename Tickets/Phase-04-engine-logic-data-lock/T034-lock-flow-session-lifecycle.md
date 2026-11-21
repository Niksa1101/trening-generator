# T034 — Lock flow & session lifecycle

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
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
- [x] AT31: after more time in the background than the timeout, the lock screen shows and no data composable exists (Robolectric with the fake clock, plus an instrumented check).
- [x] The "immediately" option locks on every return; changing the timeout takes effect right away.
- [x] Phone without a screen lock: instruction screen, no key created (test with a shadowed `KeyguardManager`).
- [ ] (NOT verified: emulator has no screen lock, see notes) Instrumented on the emulator: first start "Počni od nule" → biometric → empty app; relaunch → unlock works.
- [x] Locking destroys `SessionContainer` and clears ViewModels; `acquire()` delays the lock up to 60 s (test).
- [x] Every `DbOpenFailure` has its own handling (review T091, D127): `NotAuthenticated`, `KeystoreUnavailable` and `KeyFileReadFailed` → try again (after 3 failures in a row offer `KljucNevazi`); `SchemaMismatch` → the TECH §7.7 screen ("ažuriraj aplikaciju", offer a manual backup), never "Počni od nule"; `KeyFileWriteFailed` → a message about free space and try again. Only `needsRecovery == true` failures go to `KljucNevazi`. Tested with a fake opener.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T034-lock-flow-session-lifecycle

**Built (`android/app`, package `dev.trening.app`):**
- `lock/`: `LockState` + `LockPolicy` (pure rules: auto-lock decision, failure to state, exhaustive `when`), `SessionManager` (state/busy flows, `unlock`/`startFresh`/`startFromBackup`, `lock()`, `acquire()`/`release()`/`withSession {}` with 60 s wait then cancel, `addLockListener`, `setLockDeferral`/`onDeferralEnded`, `onProcessStopped`/`onProcessStarted`, `refresh`, `openRecovery`/`backToLock`, `consumeRestoreHandoff`), `SessionOpener` + `KeystoreSessionOpener` (KeyManager T019 + DatabaseOpener), `BiometricAuthenticator`, `AutoLockObserver` (registered in `TreningApp.onCreate`), `ScreenLockCheck`/`ElapsedTime`, `LockGate` + `LockScreens` (NoScreenLock, FirstStart, Locked, SchemaMismatch; Recovery shows the `KljucNevazi` placeholder), `strings_lock.xml`.
- `SessionContainer` is now a `ViewModelStoreOwner` with the 9 existing DAOs; `AppContainer` has `keyManager` and `sessionManager` (optional `sessionManagerFactory` for tests); `AppShell` takes `startRoute`/`onConsumeStartRoute`; `LockGate` content gets a `GateSession`.
- Extension points: T043 completes DAO list in `SessionContainer`; T056 calls `app.sessionManager.lock()` and `preferences.setLockTimeout`; T062/T044 call `sessionManager.setLockDeferral(...)` and `onDeferralEnded()`; T053/T084 use `acquire()`/`withSession` and `addLockListener`; T070 replaces the Recovery placeholder in `LockGate` (no session available there) and may pass `onManualBackup`; T061 consumes the `Restore` start route.

**Decisions:** D159-security (all of the above, incl. interpretation of "acquire delays the lock": screen locks at once, only DB close waits up to 60 s).

**Deviations / not verified:**
- Emulator `Pixel_9_Pro_XL` has no screen lock (D127) and I did not change its security settings, so the real first-start flow with `BiometricPrompt` ("Počni od nule" -> prompt -> empty app; relaunch -> unlock) is NOT verified; the box is not ticked. `RealFirstStartInstrumentedTest` is written but skipped there (needs PIN + fingerprint, `adb -e emu finger touch 1`). T045 (real phone) should cover it, as should `KeyManagerTest.produkcijskiKljucKeyInfo`.
- Instrumented on the emulator and passing: AT31 with real `ProcessLifecycleOwner` and a fake session (`AutoLockInstrumentedTest`, 2), no-screen-lock instructions without key creation (`NoScreenLockInstrumentedTest`), `MainActivityTest`; 5 passed, 1 skipped.
- Manual backup button on the schema-mismatch screen is hidden until a backup without an open session exists (T053/T061).
- Added `implementation(libs.room.runtime)` to `:app` (catalog entry already existed).

**Follow-ups:** no background timer locks the DB while the app sits in the background (only at next start/stop or deferral end); T053/T061 should provide backup export without a session for the TECH 7.7 screen; T070 builds the session-less recovery screen.

**How to verify (from `android/`):** `./gradlew preCommit`; `./gradlew :app:testDebugUnitTest --tests "dev.trening.app.lock.*"` (LockPolicyTest 7, SessionManagerTest 16, LockGateTest 12); with the emulator lock: `./gradlew :app:connectedDebugAndroidTest`.

**Phase 4 review, instrumented verification (2026-11-18):** `RealFirstStartInstrumentedTest` and `RealReunlockInstrumentedTest` each passed on a fresh Android 37 emulator with a PIN and enrolled fingerprint. The second test locked the app, reopened the existing SQLCipher database through the biometric prompt, and read back the same audit row.
