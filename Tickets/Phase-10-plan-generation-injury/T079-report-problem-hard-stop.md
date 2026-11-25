# T079 — Report problem & hard stop flow

**Phase:** 10 — Plan generation & injury flows
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T038, T054, T059, T074
**Covers:** PRD F7.1, F17, F22.1, F13.3 ("Imam ograničenja / nije mi dobro"), §1.4; DB §5.5; TECH §5.4 (safety); AT04, AT11, AT23

## What to build
`PrijaviProblem`, reachable from Danas, Trening and every timer screen.

**Symptom checklist** (the hard-stop list):
- any hard-stop symptom → a `safety_event` and an immediate stop;
- the urgent-care text appears where it applies;
- there is **no override** button.

**"Imam bol / ograničenje":**
- runs `evaluateInjury` (T038);
- turns elbow mode on, or tightens it, **immediately** (L0/P0 or a safe carry-over, shown to the user), with the disclaimer.

**In-progress session:**
- affected items get `cancelled_from_set` = the first unchecked set and `cancel_reason_code = injury_activated`;
- a `stop_remaining` adjustment is written;
- checked sets stay.

**Future days** are recomputed with `buildWeek` and written as a **safety revision confirmed immediately** (T059 safety path) from `effective_from`. Past days, set logs and tests are untouched.

Everything works offline and is idempotent (repeat tap, process death).

## Acceptance criteria
- [x] AT04: an injury on an active training → affected sets stop; restrictions apply; earlier sets are kept.
- [x] AT11: no UI path overrides a hard stop (Compose test searches for one).
- [x] AT23: a double tap or a killed process during the stop creates no duplicates or half-written state; logs are kept.
- [x] Past days are unchanged after the safety revision (test).
- [x] Reachable in one tap from Danas, Trening and the timer screens.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-24, branch ticket/T079-report-problem

**Built:**
- `:engine` `safety/` (nov paket): `replanForSafety` (sačuvani dani od `effective_from` + nove faze + `validatePlan`, prazan dan postaje odmor, izmene sa `stage = injury`) i `stopMarks` / `firstUncheckedSet` / `stopsSession` za prekid treninga u toku.
- `:data` `repo/ReportProblemRepository` (+ `ReportProblemModels`): `report` (jedna transakcija sa ključem: `safety_event`, `injury_state` + potvrđene `phase_decision`, `cancelled_from_set`, `plan_adjustment` `stop_remaining`, zatvaranje/preskakanje današnje sesije), `replanPending` (bezbednosna revizija kroz T059 `propose` sa `source = safety`, ključ `safety_replan:{ključ}`), `state`, `acknowledge`, `resolve` (tek sutradan). Dodato (append): `SessionDao.cancelSnapshotItemFrom`, `AuditDao.latestStateTransitionOf`, `SessionContainer.reportProblemRepository`.
- `:app` `domain/problem/` (use case-ovi sa `AppClock`), `feature/problem/` (`ReportProblemScreen`, `ProblemViewModel`, `ProblemDependencies`/`ProblemActions`, `strings_problem.xml`). Ruta `PrijaviProblem` (u `feature/lakat/LakatNavigation.kt`) sada otvara pravi ekran. "Danas" ima dugme "Prijavi problem ili bol" (`DANAS_REPORT_TAG`); Trening, TestDan i tajmeri već vode na istu rutu.

**Extension points:** `ReportProblemRepository.state()` exposes unresolved stops and elbow phases. `ProblemReport.Limitation` is the entry point for tightening restrictions from other flows.

**Continuation after restart:** Danas finishes a pending safety revision before applying check-in or showing the day's next action. A later report without a change to elbow restrictions leaves the pending revision discoverable. The revision carries forward recovery-phase links for the affected weeks.

**Decisions:** D212-safety and D216-safety-rebuild (DECISIONS.md).

**Deviations:**
- When the T078 baseline inputs are available, the revision runs `buildWeek` for substitution candidates. It adopts comparable substitutions at or below the saved dose and validates every affected day. Unmatched blocks and older plans are validated directly. The safety revision retains the established dates and recovery phases.
- Hard stop pre početka treninga preskače ceo današnji trening (`skip_reason = safety`); tokom treninga se prekida samo pogođeni rad (osim hitnih simptoma).
- `injury_state.status` se ne postavlja na `assessment_required` (procenu nosi `safety_event`).

**Follow-ups:** Scheduling additional elbow deload weeks inside an active cycle needs a separate calendar revision. Instrumentovana provera na telefonu (TalkBack, hitni tekst) ide u ručni tiket faze 12.

**How to verify (iz `android/`):** `./gradlew :engine:test --tests 'dev.trening.engine.safety.*'`, `./gradlew :data:testDebugUnitTest --tests 'dev.trening.data.repo.ReportProblemRepositoryTest'` (AT04, AT23 dupli ključ, pad pre i posle commit-a, prošli dani nepromenjeni), `./gradlew :app:testDebugUnitTest --tests 'dev.trening.app.feature.problem.*' --tests 'dev.trening.app.feature.danas.DanasReportEntryTest' --tests 'dev.trening.app.nav.AppNavigationTest'` (AT11, dupli tap, fontScale 2.0, 48/56dp, 360dp, TalkBack), pa `./gradlew preCommit`.
