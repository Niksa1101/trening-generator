# T048 — Retest readiness

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T038
**Covers:** PRD F18.2, F2.7, F17; TECH §4.4 (`evaluateRetestReadiness`); AT13 (engine)

## What to build
`readiness/` `evaluateRetestReadiness` (in its own model file from T009), replacing the stub.

The decision is `standard`, `submaximal`, `partial`, `defer` or `bridge`, plus the list of conditions that aren't met.

**Requirements:**
- a check-in and a review of the recent relevant sessions;
- stable systemic recovery;
- no acute illness and no safety signal;
- no significant worsening of local function or pain;
- the specific movement was tolerated.

**Rules:**
- In elbow mode, a max test of a forbidden movement stays forbidden, whatever the calendar says.
- If the criteria aren't met, propose continuing the deload and a re-check in the next available slots, or a professional assessment.
- A `bridge` without a new test is allowed with the existing conservative training maxes, when a safe dose exists.
- An unmeasured result is never estimated as a personal record.

## Acceptance criteria
- [x] AT13 engine part: an unsafe retest → defer, partial or bridge, with the missing conditions listed; no mandatory max test.
- [x] A partial retest leaves the unsafe items `deferred`.
- [x] Forbidden max tests stay forbidden in elbow mode (test).
- [x] Deterministic; Kover ≥ 90%.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T048-retest-readiness

- Implementirano u `android/engine/src/main/kotlin/dev/trening/engine/readiness/`: `evaluateRetestReadiness` (zamenjuje T009 stub) i prošireni `RetestInput` / `RetestOutcome` (`RetestModels.kt`, sva nova polja imaju podrazumevane vrednosti): ulaz dobija `recentCheckIns`, `activeInjuryRegions`, `forbiddenTests`, `safeDoseAvailable`, `recheckSlotAvailable`; izlaz `testsToRun`, `submaximalTests`, `reasons`, `recommendAssessment`. Koristi iste pomoćne funkcije kao T047 (`ReadinessEvidence.kt`), bez izmene njih.
- Ekstenzione tačke: T062/T069 (kraj ciklusa, "Retest" kartica) čitaju `decision`, `testsToRun`, `deferredTests` i `missingConditions`; `transition` guard `GUARD_CRITERIA_UNMET` za retest treba da koristi `decision != DEFER`. T068 za `bridge` koristi postojeće konzervativne training maxeve (T041/T042). Aplikacija sama puni `safeDoseAvailable` (postoji li pozitivna tolerisana doza) i `recheckSlotAvailable` (ima li još slobodnih termina u kalendaru).
- Odluka D175-engine (renumerisana posle rebase-a, vidi DECISIONS.md): preslikavanje uslova na postojeće `ReasonCode`-ove, pravila `defer`/`bridge`/`partial`/`submaximal`. Odstupanja: nema novih kodova razloga (DB §2.3 nepromenjen), pa "nedostaje pregled sesija" koristi `missing_check_in`, a "netolerisan pokret" `injury_tolerated_reference`. Bolest se čita iz `SafetySymptom.ACUTE_ILLNESS` u check-inu.
- Follow-up: UI tekstovi za nove kombinacije razloga (T062/T069, `format/` ReasonCode tekstovi su već pokriveni); nema novog tiketa.
- Provera iz `android/`: `./gradlew :engine:test --tests 'dev.trening.engine.readiness.*' --tests 'dev.trening.engine.EngineFacadeTest'` (`RetestReadinessTest`, 17 testova), pa `./gradlew preCommit`. Kover paket `readiness`: `EvaluateRetestReadiness.kt` 126/126 linija pokriveno.
