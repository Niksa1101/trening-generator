# T065 — Istorija (history)

**Phase:** 07 — Elbow policy & daily screens
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T052
**Covers:** PRD F10, F19.1 (comparability)

## What to build
A history screen, reachable from Napredak or Plan (route chosen and noted).

**The list** shows finished cycles and macrocycles, with:
- goal, template and dates, and whether elbow mode was on;
- results before and after (difference and %), only for comparable protocols;
- % of sets done (baseline / adjusted / actual);
- priorities;
- development weeks per goal.

**Opening an old cycle** shows it **read-only**, reusing the T052 plan screens.

## Acceptance criteria
- [x] Only comparable protocols are compared; a protocol change is shown as a new reference.
- [x] A read-only cycle has no editing actions (test).
- [x] Fixture-based tests for the list numbers.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-22, branch ticket/T065-history

- **Ruta:** Istorija je u grafu taba Plan (`Istorija`, paket `feature/istorija`); ulaz je dugme "Istorija ciklusa" na vrhu Plana. Napredak (T066) može da otvori isti ekran rutom `Istorija` (`navigator.navigate(Istorija)`), ništa u njegovim fajlovima nije menjano.
- **Podaci:** `HistoryRepository` (`:data` `repo/`) čita sve u jednoj transakciji (bez engine-a); čista matematika je u `HistoryMath` (poređenje pre/posle, procenti). Novi DAO upiti: `CycleDao.closedCycles`, `SessionDao.sessionsOfCycle`. Lista: makrociklusi sa završenim (`completed`/`aborted`) ciklusima, po ciklusu cilj, šablon, datumi, lakat režim, prioriteti, razvojne nedelje, rezultati pre/posle (uporedivi: razlika i %; promena protokola: "nova referenca"), serije baseline / adjusted / actual.
- **Samo za čitanje:** stari ciklus se otvara ekranima T052 sa `readOnly = true` (`PlanCycle`/`PlanWeek`/`PlanDay` rute dobile `readOnly`); `PlanPage` prikazuje traku "samo za pregled" i ne iscrtava slot `editActions` kad je `readOnly`. **Za T067 i druge:** svaka nova akcija izmene na ekranima Plana mora ići kroz `PlanPage(editActions = ...)`.
- **Odluke:** D189 (ruta, definicija tri imenioca serija, uporedivost, lakat režim prošlog ciklusa).
- **Odstupanja:** PRD ne definiše tri imenioca, pa su izabrani u D189 (baseline plan / prilagođeni plan sa snapshot-ima / započete sesije, isti brojilac). Lakat režim se izvodi iz `elbow_phase` dana plana, jer se `inputs_json` ne parsira.
- **Follow-up:** T066 treba da doda ulaz iz Napredaka; T067 (timeline) treba da koristi `readOnly`/`editActions` za akcije prekida ciklusa; makrociklus u istoriji se otvara samo kroz svoje cikluse (poseban pregled makrociklusa nije rađen).
- **Provera:** `./gradlew :data:testDebugUnitTest --tests '*History*'` (`HistoryMathTest`, `HistoryRepositoryTest`: ručno izračunat fixture 14/12/8/6 serija, 42,9/50,0/75,0 %), `./gradlew :app:testDebugUnitTest --tests '*Istorija*'` (`IstorijaTest`: lista na fontScale 2.0 bez horizontalnog skrola, read-only na sva tri nivoa, `editActions` skriven). Ažuriran `PlanBrowseTest` prolazi. Room šema nije menjana.
