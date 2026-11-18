# T042 — Recommend next cycle

**Phase:** 05 — Safety engine & schema freeze
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T027
**Covers:** PRD F14.3, F14.4; TECH §4.4 (`recommendNextCycle`); AT03

## What to build
`periodization/` `recommendNextCycle`, replacing T009's stub. Steps (F14.3):
1. **Filter** candidate templates by equipment, schedule, L/P phases, tolerated dose and whether the stimulus is achievable. When nothing is safe, propose a 1–2 week `bridge` / adaptation block.
2. **Deficit:** planned allocation = `priority × (realized_total + prospective_development_weeks)`; deficit = planned allocation − realized development weeks. Test, deload and rest weeks don't count; maintenance is shown separately.
3. **Rank** by deficit and confirmed priority, adjusted by result trend, measurement reliability, distance to a target date and the response to the previous block. Keep the same goal when its priority is high, progress is positive and recovery is good; with stagnation, check recovery, adherence and measurement quality before switching.
4. **Tie-break:** higher priority, then larger deficit, then a stable code order.
5. **Output:**
   - candidates that don't fit, with their realistic new date;
   - one recommendation, with explanation codes (2–3 sentences of text in the app);
   - allowed alternatives with their consequences;
   - the maintenance structure per goal (F14.4).

## Context for the agent
- There is no fixed sequence of goals. Three Max cycles in a row are allowed (AT03).
- The explanation is codes and arguments; text is in T036.

## Acceptance criteria
- [ ] AT03: high Max priority with good progress → Max can repeat; three consecutive Max cycles are allowed.
- [ ] Deficit math tests, including test/deload weeks excluded.
- [ ] Tie-break tests; deterministic order for identical inputs.
- [ ] No safe template → a bridge recommendation.
- [ ] Kover ≥ 90%.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-18, branch ticket/T042-recommend-next-cycle
