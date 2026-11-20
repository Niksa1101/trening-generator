# T024 — Today resolver (resolveNextAction)

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009
**Covers:** TECH §5.6; DB §5.1; PRD F13.1, F4.1, F22, §2 ("jedan sledeći korak"); D101; AT12 (rule)

## What to build
`today/`: the `TodaySnapshot` model (plain facts, no logic) and `resolveNextAction(snapshot, on)`, replacing T009's stub. It implements the **12 rules of D101 in that order** and returns one `NextAction` with its arguments.

It also returns a banner list that never replaces the main action:
- backup failed;
- no successful backup for more than 14 days, or none since onboarding;
- elbow warnings;
- today's plan was changed.

## Context for the agent
- The snapshot holds only what the rules need: active safety event, assessment flags, active macrocycle/cycle state, wizard draft step, today's plan day type and session status, open proposals (kind + priority), elbow mode and missing morning log dates, check-in done, post-workout done, cycle-end flags, next training date, backup status. Building it from the database is T060.
- Output is codes and arguments; Serbian text is in `:app` (T036).

## Acceptance criteria
- [x] One test per D101 rule, plus precedence tests for each adjacent pair of rules.
- [x] Banners never change the chosen action (test).
- [x] AT12: in elbow mode, a missing morning pain log yields "Jutarnji unos bola".
- [x] Deterministic; Kover ≥ 90%.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T024-today-resolver

**Built:** `resolveNextAction(snapshot, on)` in `engine/today/ResolveNextAction.kt` (replaces the T009 stub): the 12 D101 rules in order, plus the banner list (`backup_failed`, `backup_overdue`, `elbow_warning`, `plan_changed`) that never alters the action. `NextActionArgs` holds the argument keys (`step`, `dayType`, `dates`, `proposalKind`, `priority`, `mode`, `nextTrainingDate`) and `BACKUP_OVERDUE_DAYS` = 14. `TodaySnapshot` got one new defaulted field, `elbowWarning`.

**Extension points:** T060 builds the snapshot (fill `elbowWarning`, `missingMorningPainDates` for yesterday/day before, `lastBackupSuccess`); T036 maps `NextActionKind`/`BannerKind` + args to Serbian text. `RETEST_OR_EVALUATION` is split by `args["mode"]` = `retest` | `evaluation`.

**Decisions:** D146 (semantics of facts, args, banners; see DECISIONS.md).

**Deviations:** none from D101. Interpretations are in the decision: test day = `todayDayType == test`; rules 7-9 only while the session is not finished; `backup_overdue` is suppressed until onboarding is done. Code vs. T009 notes: no differences.

**Follow-ups:** T060 must provide `elbowWarning`; T036 text for args.

**How to verify (from `android/`):** `./gradlew :engine:test --tests "dev.trening.engine.today.*" :engine:koverVerify`, then `./gradlew preCommit`. Tests: `ResolveNextActionTest`, `EngineFacadeTest`.
