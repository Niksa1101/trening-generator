# T024 — Today resolver (resolveNextAction)

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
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
- [ ] One test per D101 rule, plus precedence tests for each adjacent pair of rules.
- [ ] Banners never change the chosen action (test).
- [ ] AT12: in elbow mode, a missing morning pain log yields "Jutarnji unos bola".
- [ ] Deterministic; Kover ≥ 90%.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T024-today-resolver

_(filled in by the agent when done)_
