# T077 — Phone: Drive backup & restore (manual)

**Phase:** 09 — Week builder & onboarding
**Status:** ready-for-user
**Run:** PARALLEL
**Owner:** user
**Blocked by:** T069, T070
**Covers:** PRD F12 PK, AT29, AT30, AT32, AT34; TECH §7.3, §6.4; D87

## What to build
A manual check on your phone that backup to Google Drive and restore work. Agents don't claim this ticket. Do it with **test data**, on a test install.

## Steps (for the user)
1. Install the latest build (as in T045). Unlock and create some test data.
2. Podešavanja → Backup: choose a folder on Google Drive and set a backup password.

## Checks
- [ ] Note which mode Drive offered: **folder** (fully automatic) or **file by file** (an agent records this in DECISIONS, D87 asks for it).
- [ ] "Napravi backup sada" creates a new dated file, and it shows up in Drive.
- [ ] Restore with a **wrong** password → a clear message, and the local data is unchanged (AT30).
- [ ] Uninstall and reinstall (or use a second phone) → first start "Imam backup" → restore → the same data, and Danas shows the same step (AT29).
- [ ] Airplane mode: the backup is still written ("zapisano u folder"), and Drive uploads it later.
- [ ] Optional, test install only: remove the phone's screen lock and set it again → the app shows "Ključ nije važeći" without crashing and offers restore (AT32). **Warning:** this deletes the app's keys.

## Completion notes
_(the user, or an agent transcribing the user's report, writes results here; failures become new tickets)_
