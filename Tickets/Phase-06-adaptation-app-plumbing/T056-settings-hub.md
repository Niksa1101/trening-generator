# T056 — Settings hub: security, sound, about & JSON export

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T017, T034, T043
**Covers:** PRD F11 (Zaključavanje, Zvuk i vibracija, Podaci: JSON izvoz), F10 (JSON izvoz), F22; TECH §5.5 (`Podesavanja`), §6.7; D104

## What to build
`Podešavanja`, filling T016's placeholder:
- **The hub** lists every sub-screen: Backup, Restore, Bezbednost, Raspored, Oprema, Prioriteti, MišićneGrupe, Podsetnici, Napredno, Podaci, OAplikaciji. Screens owned by later tickets stay placeholders until then (Backup: T069; training settings: T081; muscle groups: T085; reminders: T084).
- **Bezbednost:** lock timeout (immediately, 1, 5, 15 min, D104) and a manual "Zaključaj".
- **Zvuk i vibracija:** separate toggles, alarm vs. notification sound usage, keep screen on.
- **O aplikaciji:** app version, engine version, and licenses for fonts (OFL), Phosphor (MIT), Bouncy Castle and SQLCipher.
- **Podaci → JSON export:** an unencrypted export of all tables (same content as the backup payload) through SAF `ACTION_CREATE_DOCUMENT`. It needs a warning that the file **is not encrypted** and one confirmation.

## Context for the agent
- Deleting all data is T070; restore is T061.
- Settings that change future training (schedule, equipment…) are T081 because they need a consequence preview.

## Acceptance criteria
- [ ] Every sub-screen is reachable from the hub; the lock timeout persists and "Zaključaj" locks immediately.
- [ ] The JSON export contains every table only after confirmation, and the warning text says it is not encrypted (tests).
- [ ] The About screen lists every license.
- [ ] Works at `fontScale` 2.0; TalkBack labels on switches.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T056-settings-hub

_(filled in by the agent when done)_
