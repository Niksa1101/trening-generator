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
1. Turn on Developer options and USB debugging on the phone, connect it, accept the computer's RSA key (`adb devices` shows the phone).
2. Create the release keystore and `android/keystore.properties` with the commands in TECH §2.5. Keep the keystore and passwords outside the computer as well (password manager).
3. From `android/`: `.\gradlew.bat assembleRelease`, then `adb install -r app\build\outputs\apk\release\app-release.apk`.

## Checks
- [ ] The app asks for fingerprint/face or the phone PIN before showing anything.
- [ ] "Počni od nule" opens an empty app.
- [ ] After more than the lock timeout in the background (default 5 min), it asks to unlock again (AT31).
- [ ] The recent-apps view shows no content, and screenshots are blocked.
- [ ] No network permission: `adb shell dumpsys package dev.trening` lists no `android.permission.INTERNET`.
- [ ] Adding a new fingerprint does **not** lock you out of the data.
- [ ] On this phone (it has a PIN) run `./gradlew :data:connectedDebugAndroidTest --tests "*KeyManagerTest.produkcijskiKljucKeyInfo"`; the test must **pass**, not be skipped (the AVD has no screen lock, so T019 only skipped it; review T091).

## Completion notes
_(the user, or an agent transcribing the user's report, writes results here; failures become new tickets)_
