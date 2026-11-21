# T056 — Settings hub: security, sound, about & JSON export

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** done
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
- [x] Every sub-screen is reachable from the hub; the lock timeout persists and "Zaključaj" locks immediately.
- [x] The JSON export contains every table only after confirmation, and the warning text says it is not encrypted (tests).
- [x] The About screen lists every license.
- [x] Works at `fontScale` 2.0; TalkBack labels on switches.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T056-settings-hub

**Built (`android/app`, package `dev.trening.app.feature.podesavanja`):**
- `PodesavanjaHubScreen` (hub sa 12 redova u 3 grupe, `podesavanjaHubGroups`), `PodesavanjaPage` (okvir ekrana: Nazad, naslov, skrol), `BezbednostScreen` (radio odmah/1/5/15 min + "Zaključaj" -> `SessionManager.lock()`), `ZvukScreen` (zvuk, vibracija, ekran upaljen, alarm/obaveštenje nad `soundUsageAlarm` iz T055), `PodaciScreen` (JSON izvoz), `OAplikacijiScreen` (verzije + 5 licenci iz `assets/licenses/`). ViewModel-i u `PodesavanjaViewModels.kt`, zavisnosti u `PodesavanjaDependencies` (`lockNow`, `exportJson`, `appVersion`, `engineVersion`).
- `export/`: `ExportJsonUseCase` (isti `BackupPayload` kao backup, nešifrovan, stream; čita `SessionContainer.backupReader()` i `AppPreferences.backedUpSnapshot()` iz T053), `SafJsonExportDestination`, `JsonExportFileName`.
- Licence: `app/src/main/assets/licenses/{BouncyCastle-MIT,SQLCipher-BSD,Apache-2.0}.txt` (OFL i Phosphor su u `:core:designsystem`).
- Ostali ekrani (Raspored, Oprema, Prioriteti, MisicneGrupe, Podsetnici, Napredno, Backup, Restore) su i dalje placeholderi, ali su povezani sa huba.

**Extension points:** ekrani kasnijih tiketa menjaju samo svoj `*Screen` u `PodesavanjaScreens.kt` / `backup/` i dodaju use case u `PodesavanjaDependencies` (T081 raspored/oprema/prioriteti/napredno, T084 podsetnici, T085 mišićne grupe, T069 backup, T070 brisanje svih podataka na ekranu Podaci). `PodesavanjaPage`, `RadioGroup`/`RadioOption` i `PodesavanjaSectionHeading` su za ponovnu upotrebu.

**Decisions:** D179-ui (hub, bezbednost, zvuk, podaci/JSON izvoz, licence).

**Deviations / notes:**
- Posle rebase-a na T053 JSON izvoz koristi njegov `BackupDatabaseReader` i `backedUpSnapshot()` (nema duplikata); `format` i `format_version` ostaju u fajlu zahvaljujući `encodeDefaults = true`.
- Tekstovi licenci Bouncy Castle, SQLCipher i Apache prepisani su iz javnih upstream licenci (artefakti ih ne sadrže); uporediti pre release-a.
- `Bezbednost`, `ZvukIVibracija` i `Podaci` ekrani su sada `internal` (compose-rules `vm-injection-check` traži ViewModel u podrazumevanom parametru). `AppNavigationTest.screenTag` zna za nove tagove ekrana Podešavanja.
- Nije radjen instrumentovani test (tiket ga ne traži). Pravi SAF picker i upis fajla nisu proveravani na uređaju; test proverava da se `ACTION_CREATE_DOCUMENT` pokreće tek posle potvrde i da se bez potvrde ništa ne čita.
- Audit zapis za JSON izvoz nije pisan (samo čitanje).

**How to verify (from `android/`):** `./gradlew preCommit`; `./gradlew :app:testDebugUnitTest --tests "dev.trening.app.feature.podesavanja.*"` (`PodesavanjaHubTest`, `BezbednostTest`, `ZvukTest`, `JsonExportTest`, `JsonExportFlowTest`, `OAplikacijiTest`) i `--tests "dev.trening.app.nav.*"`.
