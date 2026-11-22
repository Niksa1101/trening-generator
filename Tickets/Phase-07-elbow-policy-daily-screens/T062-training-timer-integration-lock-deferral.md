# T062 — Training ↔ timer integration & lock deferral

**Phase:** 07 — Elbow policy & daily screens
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T054, T055
**Covers:** PRD F6.1, F6.5, F22 (Trening); TECH §6.2 (lock exception), §8.1, §8.2; AT33 (emulator part)

## What to build
The training screen and the timer working together:
- Checking a set starts the planned rest automatically. Editing the result doesn't reset the running timer (F22).
- EMOM and beep blocks open their timer screens.
- The safety stop is reachable from every timer screen (F6.5).
- The timer service starts with the training session and stops when it ends.
- Notification actions (+15 s, Preskoči, Pauza) update the screen state.
- While the timer service runs, auto-lock waits until the session ends, for at most 3 hours, through the T034 deferral hook. Normal locking resumes afterwards.

## Acceptance criteria
- [x] Compose/Robolectric: a set check starts the rest; editing the actual reps doesn't reset it.
- [x] Lock deferral test with the fake clock: no lock while the timer runs; lock after 3 hours at most and after the session ends.
- [x] The safety stop button is present on the rest, EMOM and beep screens.
- [x] Instrumented on the emulator: check a set → the rest notification counts down with the screen off (emulator lock).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T062-training-timer-integration

**Built (`android/app`):**
- `feature/trening/TreningTimers.kt`: jedino mesto koje zove `TimerController` iz ekrana Trening. `onSetChecked` pokreće servis i, preko `afterSet`/`restPlan` (T035), planiranu pauzu; izmena već čekirane serije samo obezbedi servis i ne dira tajmer (F22); kaznena serija i EMOM ne pokreću pauzu; krug superseta/kompleksa/talasa/ABS-a daje pauzu tek kad je gotov. `startEmom` (od prvog neuređenog intervala, priprema 10 s), `startBeep`, `onDayClosed` (kraj sesije tajmera).
- `TreningViewModel`: posle svakog upisa i ponovnog čitanja dana zove `TreningTimers`; nove komande `onEmomCheck`, `onStartEmom`, `onStartBeep`. `TreningModel`: `BlockModel.restBlock`/`beepTest`, `ItemModel.restItem`. `TreningParts`: dugme bloka (EMOM, beep).
- `feature/trening/TreningTimerHost.kt`: list pauze (`ConnectedRestTimerSheet`), EMOM i beep preko celog ekrana, sigurnosni stop na sva tri, traka "Tajmer u toku" kad je ekran sklonjen. `TreningScreen` ga postavlja; `TreningDependencies.timers`.
- `lock/TrainingLockDeferral.kt`: vezuje `SessionManager.setLockDeferral` za `TimerController.sessionRunning` i zove `onDeferralEnded()` na kraju sesije; `AppContainer.sessionManager` ga instalira. `AppContainer` dobija opcioni `controllerOverride`. `TimerController.markEmomChecked`.
- Akcije notifikacije (+15 s, Preskoči, Pauza) menjaju isti `controller.state` koji ekran posmatra, pa se prikaz osvežava bez dodatnog koda (provera: `TimerServiceInstrumentedTest`, T044).

**Odluke:** D186 (vidi `DECISIONS.md`: adresiranje EMOM serija po poziciji `(blok, stavka)`, `markEmomChecked`, trake i sklanjanje ekrana, odlaganje auto-locka).

**Odstupanja / napomene:**
- `EmomTimerState.blockId` = pozicija bloka, `EmomSet.planItemId` = pozicija stavke (ne ID reda): ID prelazi sa plan stavke na snapshot stavku posle prvog tapa pa ne bi preživeo ubijen proces.
- Beep blok se pokreće sa ekrana Trening i prijavljuje poslednji završeni nivo porukom; upis u `test_result` je posao ekrana testa (T063) jer ovaj ekran nema bateriju testova. `TreningScreen` ne prima povratni poziv za rezultat: T063 treba da ga doda ako beep ostaje i na ovom ekranu.
- 3 h granicu drži `LockPolicy.shouldAutoLock` (T034): zaključava se pri sledećem povratku u prvi plan ili kraju sesije, bez pozadinskog tajmera (D159).
- Instrumentovani test `TreningTimerInstrumentedTest` koristi jedan blok sa pauzom od 6 s u bazi u memoriji i pravi servis; ceo `connectedDebugAndroidTest` prošao (21 test, 2 preskočena zbog ADB faza/PIN-a).

**Follow-up:** T063 (rezultat beep testa u `test_result`, ako se beep dugme zadrži u Treningu); T079 (`PrijaviProblem` je i dalje placeholder, sigurnosni stop sa tajmera vodi tamo); T060 reconciler treba da zatvori `in_progress` sesije bez čekirane serije i da pozove `TimerController.endSession()` ako zatvara dan koji je imao servis.

**Provera (iz `android/`):** `./gradlew preCommit`; `./gradlew :app:testDebugUnitTest --tests "dev.trening.app.feature.trening.TreningTimerTest" --tests "dev.trening.app.lock.TrainingLockDeferralTest"` (8 + 4 testa); sa emulator lock-om `./gradlew :app:connectedDebugAndroidTest`.
