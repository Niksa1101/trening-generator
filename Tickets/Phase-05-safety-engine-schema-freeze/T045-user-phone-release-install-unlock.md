# T045 — Phone: signed release install & unlock (manual)

**Phase:** 05 — Safety engine & schema freeze
**Status:** ready-for-user
**Run:** PARALLEL
**Owner:** user
**Blocked by:** T034
**Covers:** TECH §2.5, §6.2, §6.5, §11.2, §11.4; PRD F1, AT31; D77, D82

## What to build
A manual check on your own phone that the signed release build installs and that locking works as designed. Agents don't claim this ticket. It doesn't block agent work.

## Steps (for the user)
1. Set a screen-lock PIN on the phone. Turn on Developer options and USB debugging, connect it, and accept the computer's RSA key. `adb devices -l` should list the phone as `device`. For the instrumented check, leave only the phone connected.
2. Use your existing release keystore, or create it and `android/keystore.properties` as described in [TECH §2.5](../../TECH.md#25-keystore-za-potpis-korisnik-ga-pravi-sam-d77). Create `%USERPROFILE%\.android-keys` first if needed. Keep a copy of the keystore and passwords somewhere safe. An existing installation can only be updated with its original signing key.
3. Run in PowerShell from `android/`:

   ```powershell
   .\gradlew.bat :app:assembleRelease
   adb install -r app\build\outputs\apk\release\app-release.apk
   ```

## Checks
- [ ] On a fresh install, "Počni od nule" requires a strong biometric or the phone PIN before opening the empty app. On subsequent locked launches, the app requires authentication before showing training content.
- [ ] After more than the lock timeout in the background (default 5 min), it asks to unlock again (AT31).
- [ ] The recent-apps view shows no content, and screenshots are blocked.
- [ ] `adb shell dumpsys package dev.trening | Select-String -SimpleMatch 'android.permission.INTERNET'` produces no output.
- [ ] Add another fingerprint in system settings while keeping the existing PIN. Return to the app, unlock it, and verify it opens the existing data.
- [ ] On this phone with the PIN set, run the Android instrumentation test from `android/`. Confirm that one test passed with zero skipped in `data/build/reports/androidTests/connected/debug/index.html`.

  ```powershell
  .\gradlew.bat :data:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=dev.trening.data.security.KeyManagerTest#produkcijskiKljucKeyInfo'
  ```

## Completion notes
_(the user, or an agent transcribing the user's report, writes results here; failures become new tickets)_
