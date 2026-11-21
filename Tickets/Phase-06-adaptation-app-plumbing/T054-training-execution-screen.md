# T054 — Training execution screen

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T018, T025, T034, T036, T043
**Covers:** PRD F5.1–F5.3, F8 (display), F9, F22 (Trening), F22.1, F22.2; DB §5.2 step 4, §5.3; TECH §5.5 (`Trening`); AT23 (duplicate tap)

## What to build
`Trening(dayDate)`, filling T016's placeholder.

**What's shown:** items in order, each with target, target RIR, band label and a short instruction.

**Logging sets:**
- One tap on a set square checks the set. It defaults to the target and the actual number can be edited.
- TH/BH parts, JR and ladder steps and EMOM rounds are checked one by one; penalty sets are counted with the stepper.
- Each tap is an idempotent set upsert (DB §5.3).
- The first checked set moves the session to `in_progress`. If there's no session yet, one is created with a snapshot of the current plan day and `readiness_status = missing`; T071 later adds the check-in path.
- Use `TreningDependencies.recordSet`. While displaying the current plan, call `recordFromPlan` with the displayed item's plan ID, cycle ID and date. It creates the session and snapshot along with the first set in one transaction. A duplicate tap with the same plan item ID resolves to the same snapshot item. After loading the snapshot, use `record` with the session and snapshot item IDs. The timer uses the same `RecordSet` operation with snapshot IDs.

**Status and skipping:**
- Day status updates automatically (T025).
- Skipping a set, an item or the whole day requires a reason: time, equipment, fatigue, pain, safety or other.

**Other content:**
- Rehab/prehab text items can be checked, with an optional dose in `rehab_log` (F9).
- ABS/HIIT blocks are shown.
- "ne mogu / preskoči / prijavi bol" options; the safety stop button routes to `PrijaviProblem`, a placeholder until T079.

**Process death:** state comes back from the database.

## Context for the agent
- Training controls ≥ 56dp (F22.2). Accessory fields (kg, cm, variant) come in T085.
- Timers are T062; leave a hook where a set check will start the rest timer.

## Acceptance criteria
- [x] One tap checks a set (Compose test); a double tap creates exactly one row.
- [x] After process recreation the screen shows the same state.
- [x] Skipping without a reason isn't possible; completed and partial status follow the checked sets automatically.
- [x] Rehab text items and ABS/HIIT render; the rehab dose is optional.
- [x] Controls are ≥ 56dp and work at `fontScale` 2.0; set squares are announced by TalkBack.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T054-training-execution-screen

**Built (`android/app`, paket `dev.trening.app.feature.trening`):**
- `TreningScreens.kt` (`TreningScreen`, `TreningView`, gornja traka sa nazad i bezbednosnim stopom, zaglavlje sa statusom i napretkom, donja primarna akcija, listovi), `TreningParts.kt` (kartica bloka, stavka, kvadratici preko `TgSetSquare`, brojač kaznenih serija, rehab kartica, listovi za izmenu broja, opcije, razlog i dozu), `TreningModel.kt` (`TreningMapper`: plan ili snapshot + `set_log` + `rehab_log` u prikazni model; brojevi iz engine-a `session/`), `TreningRepository.kt` (čitanje i komande), `TreningViewModel.kt`, `SetCheckedListener.kt`, `strings_trening.xml`.
- `:data`: `SessionDao.transitionSession` (uslovni upis po `version`); `RecordSet` više ne pokreće sesiju preskočenom serijom (D180).
- Ekstenzione tačke: `TreningDependencies.setChecked` (`SetCheckedListener`, `SetChecked.edit = true` za izmenu već čekirane serije) za pauzu u T062; `PostWorkout(dayDate)` i `PrijaviProblem` se otvaraju iz ekrana; test tagovi `TRENING_*` i `treningSquareTag(blok, stavka, indeks)`.

**Odluke:** D180 (ponašanje taga, razlozi, automatski status, kaznene serije, rehab, izmena `RecordSet`).

**Odstupanja / napomene:**
- Tap na čekiranu seriju ne poništava je (ostvarene serije se ne brišu); izmena broja je dugi pritisak. Brojač kaznenih serija pri smanjenju upisuje `done = 0` sa razlogom `other`.
- Poslednja potrebna serija odmah zatvara dan kao `completed`, pa se broj te serije posle toga ne menja (DB 5.3); ako ga treba izmeniti, to se radi pre poslednjeg čekiranja (dugi pritisak).
- `AppNavigationTest`: ruta `Trening` sada ima `TRENING_SCREEN_TAG`.
- Nisu rađene instrumentovane provere na emulatoru (tiket ih ne traži); stvarno čitanje TalkBack-a i 56dp mete na uređaju treba proveriti ručno.

**Follow-up:** T060 (reconciler) treba da zatvori sesije koje ostanu `in_progress` bez čekirane serije dana (npr. samo kaznena serija); T062 povezuje `setChecked` sa tajmerom; T085 dodaje kg/cm/varijantu za accessories; T071 check-in puni `readiness_status`.

**Provera (iz `android/`):** `./gradlew preCommit`; `./gradlew :app:testDebugUnitTest --tests 'dev.trening.app.feature.trening.*'` (`TreningRepositoryTest` 12, `TreningScreenTest` 17: tap, dupli tap, izmena, preskakanje sa razlogom, status, rehab, fontScale 2.0 i 56dp, TalkBack stanje, novi proces), `:data:testDebugUnitTest --tests '*RecordSetTest' --tests '*SessionDaoTest'`.
