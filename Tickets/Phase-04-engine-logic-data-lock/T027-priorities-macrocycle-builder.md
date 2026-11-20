# T027 — Periodization: priorities & macrocycle builder

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009
**Covers:** PRD F13.2, F13.3 (horizon, start date), F14.1, F14.2, §3.1; TECH §4.4 (`buildMacrocycle`); AT02, AT27

## What to build
`periodization/`:
- **Priorities** from the three 0–4 answers:
  - normalized to 100% with largest-remainder rounding and a stable tie-break based on the user's answers;
  - all answers 0 → 34 / 33 / 33 plus the goal the user picks as most important;
  - the user can edit the proportions before confirming.
- **`buildMacrocycle`**, replacing T009's stub:
  - simulates durations: 1-week test, development 6/7/6 weeks (from `TemplateMeta`), 1–2 transition weeks, a retest week shared with the next cycle, and elbow deloads when elbow mode is on;
  - gives real dates from the start date (default: next Monday);
  - only the first cycle is concrete; the others are `provisional`;
  - warns when the plan doesn't fit the horizon (12 / 26 / 52 weeks) and proposes fewer cycles or an extension, never shorter recovery;
  - proposes the first challenge;
  - never invents future maxes.

## Context for the agent
- Example from PRD F14.2: three 6-week blocks + 1 transition week each + 4 unique test weeks = 25 weeks; with 2 transition weeks each = 28.
- Output is codes and arguments (explanations in `:app`). `EngineStamp` and v2 `inputsHash` come from T009.
- Choosing the next cycle after a retest is T042.

## Acceptance criteria
- [x] AT02: 50/30/20 with a 26-week horizon gives a realistic plan with no invented maxes.
- [x] AT27: not enough room before the end date → an extension or fewer cycles; recovery is never cut.
- [x] Tests for the PRD F14.2 duration examples (25 and 28 weeks), the priority examples, ties and all-zero answers.
- [x] Deterministic (same input, config and date give the same output and hash).
- [x] Kover ≥ 90%.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T027-priorities-macrocycle-builder

**Built (`android/engine/src/main/kotlin/dev/trening/engine/periodization/`):**
- `Priorities.kt`: `fromAnswers` (0-4 -> percent, largest-remainder, tie-break by answer, `mostImportant`, `Goal` order; all 0 -> 34/33/33), `validate` (user-edited proportions), `defaultStartDate` (next Monday).
- `CycleDurations.kt`: week arithmetic (PRD F14.2: 25 and 28 weeks), elbow deload weeks.
- `BuildMacrocycle.kt`: replaces the T009 stub. Goals by deficit (F14.3), dates per cycle, `weeks` timeline, `provisional` for all but the first cycle, `HorizonWarning` (fewer cycles / extend, never shorter recovery), optional `targetDate`.
- `MacrocycleModels.kt`: added `transitionWeeks`, `targetDate` (input), `priorities`, `weeks`/`PlannedWeek` (output), `extensionWeeks`, `fittingCycles`, `limitedByTargetDate` (all with defaults). `EngineFacadeTest`: removed the `buildMacrocycle` stub row.

**Extension points:** T042 can reuse `Priorities` and the same deficit formula; T074 reads `MacrocyclePlan.weeks` for week kinds; UI/data (T031, wizard) store `cycles` and `priorities`.

**Decisions:** D151-engine (priorities, durations, goal order, horizon warning, target date).

**Deviations:** the horizon may be any value >= 1 (not only 12/26/52) so that an extension can be re-planned; with the default 2 transition weeks, 50/30/20 in 26 weeks fits 2 cycles and warns (3 cycles need 29 weeks; 1 transition week gives 26 and no warning). Elbow-deload weeks are only counted inside the cycle durations (no separate cycle fields beyond `elbowDeloadWeeks`).

**Follow-ups:** none required. Serbian texts for `macrocycle_extend` / `macrocycle_fewer_cycles` are T036; wizard UI shows `extensionWeeks` and `fittingCycles`.

**How to verify (from `android/`):** `./gradlew preCommit`; tests `PrioritiesTest`, `CycleDurationsTest`, `BuildMacrocycleTest` (AT02, AT27, determinism).
