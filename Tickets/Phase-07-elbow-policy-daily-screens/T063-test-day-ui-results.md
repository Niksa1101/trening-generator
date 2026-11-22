# T063 — Test day UI & result entry

**Phase:** 07 — Elbow policy & daily screens
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T018, T028, T043, T055
**Covers:** PRD F2.1–F2.6, F19.1, F19.2; TECH §5.5 (`TestDan`); DB §3.4

## What to build
`TestDan(date)`, filling T016's placeholder.
- **Tests and instructions:** the day's tests from the battery (the `resolveTests` list), each with its instructions (without or with pause, the beep protocol).
- **Result entry:**
  - the observed result (`observed`);
  - in the elbow variant, also the reported RIR, worded as "submaximal, stopped before failure", never "technical failure";
  - the beep test uses the T055 timer and records the level automatically, with manual correction allowed.
- **Band retest prompt** when a result is below the minimum (Z, Zs, N or P < 5, S < 15, A < 10). The band label is entered as text and saved.
- **Display:** derived values are shown as derived; deferred tests are marked.
- **Editing:** results can be edited until the battery is locked.
- **Optional body mass** entry (`body_metric`).
- **Battery transitions:** `planned → in_progress` through the runner.

## Context for the agent
- "Zaključaj rezultate" (lock and generate the plan) is T082.

## Acceptance criteria
- [x] Below-minimum results trigger the band retest prompt, and the band label is saved.
- [x] The elbow variant shows only allowed tests and the RIR field; the wording never says "tehnički otkaz".
- [x] The beep timer records the last completed level automatically.
- [x] Edits are possible until locked and blocked afterwards.
- [x] Derived values are never shown as measured.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-22, branch ticket/T063-test-day-ui-results

**Built:**
- `:engine` `trainingmax/TestConditions.kt`: `testConditionsKey`, `TEST_PROTOCOL_VERSION`, `estimatedMax`, `normalizeBandLabel`, `testComparability` (test: `TestConditionsTest`).
- `:data`: `repo/TestObservationRepository` (`SessionContainer.testObservationRepository`): upis/izmena jednog reda po `(baterija, test)`, prvi upis pokrece bateriju `planned -> in_progress` kroz `TransitionRunner`, zakljucana/otkazana baterija vraca `BatteryClosed`; `TestDao` dobija `batteryCovering(date)`, `latestLockedBatteryBefore`, `previousObservedObservation`; `TestMappers` sada prenosi `bandLabel` (test: `TestObservationRepositoryTest`).
- `:app` `feature/test/`: `TestDayModel` (cist model iz `resolveTests` + `TestWeekTemplate`), `TestTexts`, `TestDayRepository` (citanje i upis; jedini put upisa rezultata), `TestDanViewModel`, `TestDanScreens` (ekran, kartice, izvedene/odlozene, telesna masa), `TestResultSheet` (unos: rezultat, RIR 0-5, guma kao tekst), `strings_test.xml`. Beep: isti `TreningTimers`/`TreningTimerHost` kao Trening, rezultat se upisuje automatski.
- Trening ekran (T062): `TreningTimers.startBeepTest`, `TreningScreen.onBeepResult` upisuje nivo u bateriju (`TreningDependencies.testResults`), poruka `trening_beep_result_saved`.

**Extension points:** T082 dodaje "Zakljucaj rezultate" na kraj `DayContent` u `TestDanScreens.kt` (model ima `locked`, `entered`, `required`; posle zakljucavanja se unos sam gasi). T075/T078 treba da upisu bateriju (`test_battery` sa `start_date`/`end_date` koji pokrivaju nedelju, `required_codes_json` kao JSON niz kodova iz `resolveTests`); plan dani test nedelje nisu potrebni ekranu. T086 treba da prosledi `nextGoal` retesta (ekran za sada koristi cilj ciklusa).

**Decisions:** D191 (ekran TestDan: lista testova, unos, beep, guma).

**Deviations / notes:**
- Testovi dana se racunaju iz engine-a, ne citaju iz `plan_day` (nijedan tiket jos ne upisuje plan dane test nedelje); dan bez testova je pregled cele nedelje.
- Engine `testInstructions` kaze "tehnicki otkaz" u lakat varijanti: za submaksimalni test i kalibraciju ekran koristi svoj tekst (`TestTexts`), engine nedirnut zbog parity-ja.
- Izmene posmatranja ne prolaze kroz `TransitionRunner` (samo `start`), da audit ne raste sa svakim unosom; zakljucavanje brani repozitorijum + DB trigger.
- `session_id` / `plan_block_id` ostaju prazni. Telesna masa uneta posle rezultata ne menja vec upisane `body_mass_g`.
- Nije radjen instrumentovani test (tiket ga ne trazi). Pravi zvuk/tajmer beep testa, TalkBack i 56dp mete na uredjaju treba proveriti rucno (T089).

**Follow-ups:** T082 (dugme zakljucavanja, TM revizije); T075 (upis baterije + `required_codes_json`); T086 (`nextGoal`, retest baterija); T079 (`PrijaviProblem` je placeholder, "Prijavi bol" vodi tamo).

**How to verify (from `android/`):** `./gradlew preCommit`; `:app:testDebugUnitTest --tests "dev.trening.app.feature.test.*"` (`TestDayModelTest` 14, `TestDanScreenTest` 11, `TestDayRepositoryTest` 4), `:data:testDebugUnitTest --tests "*TestObservationRepositoryTest"`, `:engine:test --tests "*TestConditionsTest"`.
