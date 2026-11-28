# T087 — Cycle evaluation & next-cycle recommendation

**Phase:** 12 — Cycle closure & release
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T042, T086
**Covers:** PRD F22 (Evaluacija), F14.3, F14.2, F10, F19.3 PK; DB §5.6, §5.9; TECH §5.5 (`Evaluacija`); AT03, AT14

## What to build
`Evaluacija(cycleId)`:
- before/after on the same protocols; omitted tests are marked;
- planned and adjusted adherence %;
- the recovery trend;
- muscle specialization.

It gives **one** recommendation (`recommendNextCycle`, T042) and a "Nastavi" button. An optional "Izmeni" offers another allowed challenge with its consequences, or a change of goals or horizon through a macrocycle revision.

**"Nastavi"** runs in one transaction:
- the cycle becomes `completed`;
- the next cycle is activated with `initial_battery_id` = the retest battery, so there is **no new test week** (DB §5.6);
- TM revisions for the next cycle: `retest` for observed results, `carried_over` (conservative) for deferred ones, `derived` where Sistem allows;
- the plan is generated (T078);
- the status is `training`, or `bridge` when there's no base.

**After the last cycle:** the macrocycle goes to `review`, then a final evaluation, then `completed`. It can seed the next macrocycle without new tests.

## Acceptance criteria
- [x] AT03: high Max priority with good progress → the recommendation can be Max again.
- [x] AT14: a valid, compatible retest is reused by the next cycle, with no duplicate test week or date.
- [x] Exactly one recommendation, not a list; "Izmeni" shows the consequences.
- [x] Macrocycle completion only after the last cycle (guard test).
- [x] Definition of done (README §4).

## Completion notes

`CycleEvaluationReader` composes the test comparisons, baseline and adjusted adherence, recovery history and specialization. `CycleContinuationRepository` records the evaluation and applies the next-cycle decision in one Room transaction. The next cycle points to the same locked battery and starts development after the old cycle and battery end. A measured result has reason `retest`. A confirmed base carried over for an omitted result uses 80% of the previous value, rounded down. Sistem derivations supply further bases where applicable.

`CyclePlanRepositoryTest` verifies reuse of the original observation, the conservative training max, distinct dates, repeat confirmation and the guard against closing a macrocycle with a proposed cycle. The targeted run reported 9 passing tests.

The `Evaluacija` screen shows one recommended challenge. `Izmeni` reveals the permitted alternatives and the consequences of selecting one. The macrocycle review shows aggregate adherence, completed and aborted cycles, and development weeks before the final confirmation. `EvaluacijaScreenTest` verified the recommendation and choice at 360 dp and font scale 2. The 11 `AppNavigationTest` cases passed. `CycleEvaluationReaderTest` covers AT03, result comparability, omitted tests, adherence, recovery and specialization.
