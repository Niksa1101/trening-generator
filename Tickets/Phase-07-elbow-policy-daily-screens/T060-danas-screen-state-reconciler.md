# T060 — Danas screen & state reconciler

**Phase:** 07 — Elbow policy & daily screens
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T017, T024, T034, T051
**Covers:** PRD F4.1, F13.1, F22 (Danas), §2 (Danas < 1 s), §7 (performance); TECH §5.6; DB §5.1; D101

## What to build
The home screen, filling T016's `Danas` placeholder.

**Snapshot:** `TodaySnapshot` is built from **one read transaction** using the DB §5.1 queries.

**`StateReconciler`** runs first. It applies date-driven transitions through the runner (T051) with `auto:…:{date}` keys:
- `training → deload` on the first planned deload day;
- `deload` / `taper → retesting`;
- macrocycle `active → review` after the last cycle;
- proposals whose basis changed → `expired`.

**UI:**
- one dominant 56dp action chosen by `resolveNextAction` (T024, D101 rules), routing to the right screen; screens that don't exist yet are T016 placeholders;
- cycle goal, phase and expected duration;
- today's change with its reason ("Danas 2 serije manje zbog umora");
- rest days show "Odmor" and the next training date;
- a banner slot above the action. Backup banners are wired in T069, elbow and day-change banners here.

## Context for the agent
- Never generate a plan from this screen.
- Measure the target from PRD §2: Danas in < 1 s after unlock. Use a fixture DB with about 52 weeks of data on the emulator and record the result.

## Acceptance criteria
- [x] Compose tests: each of the 12 D101 rules shows the right action from a fixture DB state.
- [x] The reconciler is idempotent: running twice on the same day gives one transition and one audit row.
- [x] Banners never replace the main action.
- [x] Measured: Danas renders in < 1 s on the emulator with the 52-week fixture (result in completion notes).
- [x] The main action stays visible at `fontScale` 2.0.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T060-danas-screen

**Built.**
- `:data`: `db/dao/TodayDao` (upiti za Danas i uslovni upisi isteka predloga, registrovan u `TreningDatabase`), `repo/TodayReader` (`TodayState` = `TodaySnapshot` + `TodayView`, jedna `withTransaction`), `repo/TodayState` (modeli, `BackupFacts`), `tx/StateReconciler` (prelazi po datumu kroz `TransitionRunner`, ključevi `auto:…:{datum}`).
- `:app` `feature/danas/`: `TodayLoader` (reconcile, pa read, pa `resolveNextAction`; nikad ne generiše plan), `DanasViewModel`, `DanasScreens` (dugme 56dp zakucano uz dno, baneri iznad kartice akcije, kartice ciklusa, dana i današnje promene), `DanasDestination` (akcija i baner na rutu ili tab; jedino mesto koje menjaju T059/T080/T079 kad zamene placeholdere), `DanasText`, `strings_danas.xml`; `SessionContainer.todayReader` i `.stateReconciler`.
- Backup činjenice se čitaju iz `AppPreferences` (`PreferenceBackupFacts`), pa baneri za backup rade; T069 dopunjuje poruke i dugmad.
- Stari testovi koji su tražili placeholder `Danas` (`MainActivityDeepLinkTest`, `MainActivitySecurityTest`, `AppNavigationTest`, `MainActivityTest`, `LockFlowTest`) sada traže `DANAS_SCREEN_TAG`.

**Merenje (AC 4).** Emulator `Pixel_9_Pro_XL`, prava SQLCipher baza sa podacima za 52 nedelje (4 ciklusa, ~455 dana plana, ~5k blokova i stavki, ~200 završenih sesija i check-in-ova, 28 unosa bola lakta), `DanasPerformanceInstrumentedTest`: otvaranje baze 16-29 ms, prvi prikaz glavne akcije posle već komponovanog zaključanog ekrana 406-508 ms, ukupno **422 i 538 ms** (cilj < 1 s). Toplo ponovno učitavanje 14-32 ms. Hladan Compose bez prethodnog ekrana (prvi pokušaj) je trajao ~1,5 s; u aplikaciji je ekran za zaključavanje već komponovan, pa to nije slučaj posle otključavanja.

**Odluke:** D187 (vidi DECISIONS.md): tumačenje činjenica, korake reconcilera, rute i merenje.

**Odstupanja / napomene.**
- Baneri backupa su povezani odmah (ticket ih je ostavio za T069), jer su činjenice već u preferences-ima.
- Predlozi TM i dodatne vežbe nemaju `based_on_version`, pa ih reconciler ne ističe.
- `CONFIRM_PROPOSAL` za `plan_version` otvara T059 `RevisionSheetHost` na samom Danas ekranu (bez recomputer-a; po odluci se ekran osvežava), ostali predlozi (TM, dodatna vežba, makrociklus) vode na tab Plan; "Jutarnji unos bola" i faza lakta vode na `Lakat` (placeholder do T080).
- `retesting` se ulazi datumom (retest nedelja) sa spremnošću `standard`; dnevna provera spremnosti ostaje na danu testa (T063).

**Follow-ups.** T080/T081/T083/T085: zameniti rutu za svoju vrstu predloga u `DanasDestination.kt` (faza lakta i oporavak vode na `Lakat`). T062: `StateReconciler` ne zatvara sesije, pa ne poziva `TimerController.endSession()`. T069: dopuniti backup banere. T080/T079: rute `Lakat`/`PrijaviProblem`. T063/T082/T086/T087: kraj testa se prepoznaje po zaključanoj bateriji ciklusa (`initial_battery_id` / `retest_battery_id`).

**How to verify (iz `android/`).** `./gradlew preCommit`; `./gradlew :data:testDebugUnitTest --tests "dev.trening.data.repo.TodayReaderTest" --tests "dev.trening.data.tx.StateReconcilerTest"`; `./gradlew :app:testDebugUnitTest --tests "dev.trening.app.feature.danas.*"` (12 pravila D101, baneri, fontScale 2.0, reconciler kroz ekran); emulator: `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.trening.app.feature.danas.DanasPerformanceInstrumentedTest`, rezultat u `adb logcat -s DanasPerf`.

