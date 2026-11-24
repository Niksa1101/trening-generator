# T076 — Post-workout entry & reactive deload proposal

**Phase:** 09 — Week builder & onboarding
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T040, T059, T071
**Covers:** PRD F5.5, F16.1 (post-workout), F16.3, F18.1; TECH §5.5 (`PostWorkout`); AT10 (app)

## What to build
**`PostWorkout` sheet:**
- RIR of the last relevant work set for each main exercise (RIR of earlier sets optional);
- session RPE 1–10 and duration;
- pain after training, by side and location (elbow);
- whether EMOM intervals were finished without losing technique;
- skip reasons where missing.

Values are saved on the session and set logs.

**After saving**, the trend is evaluated (T047). If it triggers, a reactive deload or pause proposal is created through the revision machinery (T059), with its reason and one confirmation:
- confirming adds the deload weeks and pauses the template index (T040);
- rejecting keeps a plan that passes the hard stop;
- after one easier session, the previous high volume isn't restored automatically.

## Acceptance criteria
- [x] AT10: with a fixture history of 2 of 3 comparable sessions poorly tolerated → a reactive deload proposal on Danas ("Potvrdi promenu") with its reason.
- [x] Confirm → a revision with deload weeks and a paused template index; reject → the plan stays.
- [x] Saving post-workout data twice is idempotent.
- [x] Main fields need one tap each; works at `fontScale` 2.0.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-24, branch ticket/T076-post-workout-reactive-deload

**Built.**
- `:engine` `readiness/PostWorkoutTolerance.kt`: `PostWorkoutFacts` (session RPE, bol posle, EMOM tehnika, RIR deficit, serije preskočene zbog tela) sa `toleratedWell` / `confirmedTolerated` / `worseRir`; pragovi u `PostWorkoutThresholds` (D208). `recovery/ReactiveRecovery.kt`: `buildReactiveRecovery` pravi reaktivni deload (ili pauzu kad nema tolerisane nedelje) kao revidiran plan od sačuvanog važećeg plana: ostatak tekuće nedelje ostaje, sledeća razvojna nedelja je deload (`shapeRecoveryWeek`, T040, plus `validatePlan`), pa se ponavlja poslednja tolerisana nedelja, pa se ostatak pomera za 2 nedelje (pauza: 1). Kurzor šablona preko `advanceTemplate` / `resumeTemplate` (T040).
- `:data` `repo/`: `PostWorkoutRepository` (`setup`, `save`; jedna transakcija, idempotentno), `PostWorkoutModels`, `SessionTolerances` (čita `SessionEvidence` / `SessionTolerance` iz sesija, serija i bola; ključ uporedivosti `SessionComparisonKey`), `ReactiveDeloadRepository` (`evaluate`: `evaluateReadiness` nad prozorom, `buildReactiveRecovery`, upis `recovery_phase` + predlog kroz `PlanRevisionRepository.propose`). Dopune zajedničkih mesta (samo dodavanje): `SessionDao` (bol posle treninga, `savePostWorkout`), `CheckInRepository.painSpecs` / `recentCheckIns`, `SessionContainer.postWorkoutRepository`.
- `:app`: `domain/checkin/PostWorkoutUseCases.kt`, `feature/checkin/` `PostWorkoutScreens` / `Form` / `Logic` / `ViewModel` (zamenjuje placeholder; `CheckInDependencies.postWorkout`), `format/ReactiveDeloadText.kt` (srpsko objašnjenje uz predlog), `strings_checkin.xml` (`postworkout_*`). Danas: predlog faze oporavka uz otvorenu reviziju plana otvara list "Potvrdi promenu".

**Extension points.** T083: `SessionTolerances.evidence(session).toTolerance()` daje `SessionTolerance` sa `comparison`, `performanceRatio` i `worseRir` za `proposeTrainingMaxRevision` (T076 ga ne koristi). T078/T086: `ReactiveRecoveryInput` čita samo `GeneratedWeek` / `GeneratedDay`, pa radi nad bilo kojim baseline-om; T079/T080 mogu da dele `PostWorkoutRepository.save` pain tok.

**Decisions:** D208 (tolerancija iz unosa), D209 (reaktivni deload / pauza kao revizija sačuvanog plana), D210 (ekran unosa posle treninga).

**Deviations / notes.**
- "Deload weeks": deload nedelja + ponavljanje poslednje tolerisane nedelje (ukupno 2 nedelje, F18.1 "ponavljanje prethodne podnošljive"); pauza (1 nedelja) kad tolerisane nedelje nema. Deload počinje prvom nedeljom koja počinje na/posle `effective_from`, ne usred nedelje (raspored po danima ostaje isti); ostatak tekuće nedelje štite dnevna korekcija i hard stop.
- "Pauziran šablon" je `recovery_phase.paused_template_week` / `resume_template_week`; `cycle.template_week_cursor` nijedan tok ne piše pa se ne menja. Datumi drugih planiranih faza (planirani deload, lakat deload) u `recovery_phase` redovima se ne pomeraju zajedno sa planom: follow-up za T078 (kad piše te redove) ili T086.
- Trening bez unosa posle treninga se ne računa kao loše podnet (ni kao potvrđeno tolerisan); tolerisana nedelja za oslonac traži unos u svim sesijama.
- Engine `ReactiveSkip.NOT_SAFE` i grana `POSTPONED` nisu dostižne iz testova (nijedan dan sa fazom ne daje `hardStop` bez sigurnosnog događaja); sigurnosni tok je T079.
- `proposeTrainingMaxRevision` iz `evaluateReadiness` se ne koristi (T083). Room entiteti i šema nisu menjani (`1.json` nepromenjen). Instrumented testovi nisu traženi; ekran je pokriven Robolectric Compose testovima (uključujući `fontScale` 2.0). TalkBack i izgled na stvarnom telefonu nisu proveravani.

**Follow-ups.** T080: jutarnji bol sutradan i regresija lakta ne idu kroz ovaj tok. T078/T086: pomeranje datuma planiranih faza posle revizije.

**How to verify (from `android/`).** `./gradlew :engine:test --tests "dev.trening.engine.recovery.ReactiveRecoveryTest" --tests "dev.trening.engine.readiness.PostWorkoutToleranceTest"`; `./gradlew :data:testDebugUnitTest --tests "dev.trening.data.repo.ReactiveDeloadTest" --tests "dev.trening.data.repo.PostWorkoutRepositoryTest"` (`ReactiveDeloadTest` 11: AT10, potvrda, odbijanje, pauza, dupla procena, namerno smanjene sesije, već-oporavak); `./gradlew :app:testDebugUnitTest --tests "dev.trening.app.feature.checkin.PostWorkout*" --tests "dev.trening.app.feature.danas.DanasDestinationTest"` (`PostWorkoutScreenTest` 10 uključuje `fontScale` 2.0); zatim `./gradlew preCommit`.
