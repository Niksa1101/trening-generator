# T086 — Retest & continuation into the next cycle

**Phase:** 12 — Cycle closure & release
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T048, T059, T082
**Covers:** PRD F18.2, F2.7, F3.3, §3.1; DB §5.6; AT13

## What to build
**Before the retest:**
- a check-in and a review of recent sessions;
- `evaluateRetestReadiness` (T048) gives a proposal (standard, submaximal, partial, defer or bridge) with one confirmation.

**Defer or bridge:** the macrocycle dates move through a macrocycle revision. Recovery is never cut.

**The retest battery:**
- includes the burpee test when the next planned cycle is Izdržljivost;
- a partial retest leaves deferred items, which don't block the rest of a safe plan;
- it runs through the T063 test day UI.

**Locking the retest:** key `lock:test_battery:{id}:v{v}`; comparability is computed against the initial test (`reference_observation_id`).

The Danas "Retest" action routes here.

## Context for the agent
- Using the retest as the next cycle's initial test, and the next plan itself, belong to T087, after the evaluation and "Nastavi".

## Acceptance criteria
- [x] AT13: an unsafe retest → defer, partial or bridge; the macrocycle is shifted; no forced max test.
- [x] A deferred item doesn't block the plan (test).
- [x] The burpee test is added only when the next cycle is Izdržljivost.
- [x] Comparability is stored on each retest observation.
- [x] Definition of done (README §4).

## Completion notes
- Danas otvara proveru retesta. Sačuvani check-in i dokazi iz nedavnih sesija daju jedan predlog. Potvrda ponovo čita dokaze, pa pokreće TestDan ili pomera retest i okvirne cikluse u istoj transakciji.
- TestDan učitava potvrđene protokole i redove odloženih testova. Burpi se planira za naredni cilj Izdržljivost. Zaključavanje poredi zapise sa početnom baterijom ciklusa i predaje Danas evaluaciji.
- D221 opisuje promenu kalendarskog reconciler-a, odlaganje submaksimalno neizvodljivih protokola, uslove prelazne nedelje i zapise bez promene Room šeme.
- Provere iz `android/`: `./gradlew :data:testDebugUnitTest --tests '*RetestRepositoryTest' --tests '*StateReconcilerTest' --tests '*TestObservationRepositoryTest'` i `./gradlew :app:testDebugUnitTest --tests '*Danas*Test' --tests '*TestDan*Test' --tests '*TestDay*Test'`.
