# T080 — Pain log, Lakat screen & phase decisions

**Phase:** 10 — Plan generation & injury flows
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T038, T059, T074
**Covers:** PRD F7.1, F7.7–F7.11, F17, §1.4; DB §3.7, §5.5 (step 4); D101 (rule 6); AT12

## What to build
**Pain log entry**, after training and the next morning:
- 0–10 for the left and right elbow, outer (tennis) and inner (golfer's);
- optional exercise, function / ROM and note;
- upserted by natural key.

The morning entry is what Danas rule 6 (D101) opens.

**`Lakat` screen:**
- current L and P phases and their history by date;
- the restrictions in plain words;
- the medical disclaimer (PRD §1.4);
- any open proposal.

**Phase decisions:**
- after each log, `evaluateInjury` / `proposePhase` runs; a forward or repeat result becomes a `phase_decision` proposal;
- confirming creates a revision from the first unstarted day (T059);
- a regression applies immediately;
- turning elbow mode **off** needs one confirmation and met criteria;
- L and P are decided independently.

## Acceptance criteria
- [ ] AT12: no morning log → no automatic L/P progression, and Danas asks for the log.
- [ ] P never goes automatically to P0 from P2–P4; a regression applies immediately; forward needs a confirmation.
- [ ] Confirm → a revision; the old future days stay in history (test).
- [ ] The pain entry uses one-tap scales and works at `fontScale` 2.0; no pain value appears in a notification.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-24, branch ticket/T080-pain-log-lakat

- `feature/lakat/` prikazuje trenutne L/P faze, istoriju i ograničenja, medicinsku napomenu, otvorene predloge i potvrdu za kraj režima. `LakatBol` otvara četiri skale (levi/desni × spolja/unutra) sa opcionom vežbom, funkcijom, opsegom pokreta i beleškom. Danas otvara jutarnji unos direktno. Unos posle treninga vodi u detaljni dnevnik.
- `ElbowRepository` i `ElbowEvidence` čuvaju dnevnik lokalno, pozivaju `evaluateInjury`, formiraju nezavisne L/P odluke i koriste T059 za potvrđene revizije. Potvrda ponovo proverava aktuelne dokaze i odbacuje zastareo predlog, uključujući naknadno nedostajući jutarnji unos. T079 je ulaz za prijavu simptoma i zaustavljanje tekuće sesije. Nema izmene Room šeme.
- D214-injury opisuje upotrebu već sačuvanog sažetka i konzervativnu reviziju doze. Labavija faza se potvrđuje i beleži u istoriji. Ranije smanjeno opterećenje ostaje do novog generisanja. Jutarnja akcija iz Danas nema notifikaciju sa zdravstvenim podacima.
- Ciljane provere iz `android/`: `./gradlew :engine:test --tests '*PhaseDecisionsTest' :data:testDebugUnitTest --tests '*ElbowRepositoryTest' :app:testDebugUnitTest --tests '*PainEntryScreenTest' --tests '*DanasDestinationTest' --tests '*AppNavigationTest'`. `PainEntryScreenTest` cilja širinu 360 dp, dvostruki font i mete od najmanje 48 dp. Završni `preCommit` i status tiketa potvrđuje koordinator posle integracije.
