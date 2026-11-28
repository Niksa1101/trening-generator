# T093 — Next cycle after abort

**Phase:** 12 — Cycle closure & release
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T078, T082, T087
**Covers:** PRD F4.3, F19, F22.2; DB §5.9; T067, T092

## What to build

When a cycle is `aborted`, Danas (`RETEST_OR_EVALUATION`, evaluation mode, `evaluationCycleId`) opens “Ciklus je prekinut”. Show completed sessions and the abort date, one recommendation with its action button, and “Izmeni” to choose the alternative.

- **Nastavi sa sledećim ciklusom.** Confirm a new macrocycle revision (DB §5.9) that reschedules the remaining provisional cycles from the chosen date. Activate the next cycle in `testing` with a new initial test week (T082). Reuse a locked battery only if it is recent enough and comparable. Choose and record the recency and comparability rule in `DECISIONS.md` using Sistem and PRD F19.
- **Završi makrociklus.** Apply `active → review → completed`, then offer a new macrocycle through the wizard (T075).

Keep the existing reconciler behavior. The user chooses how to proceed.

## Context for the agent

T078 generates cycle plans, T082 provides the initial test week, and T087 provides the evaluation route and recommendation. Reuse the macrocycle revision and idempotent transition infrastructure.

## Acceptance criteria

- [x] After a middle cycle is aborted, Danas offers exactly one next step and “Izmeni” exposes the alternative.
- [x] “Nastavi” starts the next cycle in `testing` with its test week starting on the chosen date and no duplicate dates.
- [x] “Završi” leaves the macrocycle `completed` and the wizard offers a new one.
- [x] A double tap produces only one revision.
- [x] After aborting the last cycle, the existing reconciler still takes the macrocycle to `review`.
- [x] Definition of done (README §4).

## Completion notes
- Danas opens the aborted cycle review with the abort date and completed sessions. The primary action continues the planned macrocycle with a chosen start date. “Izmeni” exposes the option to close it and return to Danas for a new wizard.
- `AbortContinuationRepository` confirms one date revision with the updated provisional cycle dates and activates the next cycle in the same transaction. A new initial battery uses the T082 flow. A compatible locked retest is reused by ID with baseline generation. Dates are checked against prior test weeks. Finishing discards the provisional tail and uses the existing review and completion transitions. The existing reconciler still moves the macrocycle into review after the last abort.
- The 14-day limit and exact test conditions are recorded in D223. `AbortContinuationRepositoryTest` covers the Danas decision, date collisions, concurrent confirmation, discard and wizard return, review after the final abort, and recency and compatibility checks.
