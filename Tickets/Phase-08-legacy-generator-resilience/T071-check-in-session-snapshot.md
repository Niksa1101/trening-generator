# T071 — Check-in & session snapshot

**Phase:** 08 — Legacy generator & resilience
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T047, T054, T060
**Covers:** PRD F16.1, F16.2, F13.3 (Hashimoto context), F22.1; DB §5.2; TECH §5.5 (`CheckIn`); D78; AT09, AT23 (offline)

## What to build
**`CheckIn` bottom sheet**, about 15–30 seconds:
- sleep hours (entered by hand) and sleep quality 1–5;
- energy, fatigue and stress 1–5;
- pain per region 0–10;
- new or unusual symptoms yes/no. "Yes" leads to the safety questions and the hard-stop path (link to `PrijaviProblem`, T079).

Morning heart rate is optional, hidden under "Više". The extended questionnaire appears only when there's a problem signal (Hashimoto context guidance shown when relevant).

**`SubmitCheckInUseCase`** (DB §5.2):
1. Upsert `readiness_log` and the `pre_treninga` `pain_log`.
2. Run `evaluateReadiness` (T047).
3. Upsert the session. If it isn't started, replace its snapshot, write `plan_adjustment` rows, and set the status to `ready` or `adjusted`. Write the audit entry.

**Danas** shows the adjustment and its reason before the start. The user can reduce further or skip, but never go above the cap. "Počni trening" without a check-in keeps the `missing` path from T054, with no load increase.

## Acceptance criteria
- [x] AT09: one bad night with everything else good → no cycle change; at most a small, explained correction.
- [x] A duplicate submit is idempotent; resubmitting before the start replaces the snapshot; after the start it can't change it.
- [x] The change and its reason text are visible before the start; extra reduction works; nothing can exceed the cap.
- [x] HR is hidden behind "Više"; the extended questionnaire only appears on a signal.
- [x] Works offline (no network code at all) at `fontScale` 2.0; one tap per scale answer.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-23, branch ticket/T071-check-in-session-snapshot

**Built.**
- `:engine` `readiness/DayReduction.kt`: `reduceDayByUser(day, config)` = the yellow-day reduction (`reduceDay`) with reason `USER_REDUCE`, source `user`, validated with the current day as the cap reference (a dose can never grow). `ReduceByUserTest`.
- `:data` `repo/`: `CheckInRepository` (one Room transaction: read, `evaluateReadiness`, upsert `readiness_log` + `pre_treninga` `pain_log`, upsert session, replace snapshot, `plan_adjustment` rows, `state_transition` + `audit_log` `session_readied`), `CheckInModels` (`CheckInAnswers`, `CheckInResult`, `CheckInOutcome.Saved/Locked`, `CheckInSetup`), `SessionSnapshotWriter` (copies unchanged blocks/items row by row, rebuilds changed ones, remaps adjustments). Extras: `SessionDao` check-in queries, `TodayView.readiness`.
- `:app`: `domain/checkin/CheckInUseCases.kt` (`LoadCheckInUseCase`, `SubmitCheckInUseCase`, `ReduceFurtherUseCase`, `ReapplyCheckInUseCase`), `SessionContainer.checkInRepository`, `feature/checkin/` (`CheckInScreen` full-width dialog route, `CheckInViewModel`, `CheckInLogic`, `CheckInForm`, `CheckInResultView`, `CheckInText`, `CheckInDependencies` with an `actions` seam), `strings_checkin.xml`.
- Danas: card "Provera spremnosti" (status as a word + "Pregled i izmena" opens the result), `TodayLoader` re-applies a stored check-in after a plan revision. Trening: red banner when the session readiness is red.

**Extension points.** `CheckInRepository.submit/reduceFurther/reapplyStored/setup/result`; `CheckInOutcome.Locked` when the session already started; `writeSessionSnapshot` can write any `DraftDay` as a session snapshot (T076 or later tickets can reuse it); `CheckInDependencies` already has the factory slot for T076's `PostWorkout`.

**Decisions:** D205 (questions, regions, extended questionnaire, snapshot rules, red day, user reduction, re-apply, trend left to T076).

**Deviations / notes.**
- `CheckIn` stays a nav dialog (T016) but is rendered full-screen (`usePlatformDefaultWidth = false`), not a `ModalBottomSheet`, because a sheet inside a nav dialog is a window inside a window.
- Rest and test days get only `readiness_log` and pain (no snapshot; TestDan does not use session snapshots). TestDan can read `readiness_log.status` later (follow-up for T086/T087 if they want the daily test gate).
- Red check-in gives a snapshot without blocks (the validator removes all work). The user can still skip the day; nothing re-adds the plan except a corrected check-in before the start.
- Sleep hours are a whole-hour scale (3-10) plus a "half hour" switch; the boundary values 3 and 10 are stored as is.
- `recentSessions` / comparison key are not sent to `evaluateReadiness` (T076 builds `SessionTolerance`); `proposeReactiveDeload` is ignored here.
- Not run on the emulator (the ticket names no instrumented test).

**Follow-ups.** T079: `PrijaviProblem` is still a placeholder; check-in only links to it and writes no `safety_event`. T076: feed `SessionTolerance` and act on `proposeReactiveDeload`/`proposeTrainingMaxRevision`. T080: its morning pain log can reuse `CheckInRepository.setup()` pain specs.

**How to verify (from `android/`).** `./gradlew preCommit`; `./gradlew :engine:test --tests "dev.trening.engine.readiness.*"`; `./gradlew :app:testDebugUnitTest --tests "dev.trening.app.feature.checkin.*" --tests "dev.trening.app.feature.danas.*"` (`CheckInRepositoryTest` 15: AT09, idempotent key, replace before start, locked after start, reduce further, red, pain upsert, active injury, rest day, HR, re-apply, missing path; `CheckInScreenTest` 14: one tap per scale, HR behind "Vise", extended questionnaire only on a signal, symptoms to `PrijaviProblem`, result and reduce, `fontScale` 2.0).
