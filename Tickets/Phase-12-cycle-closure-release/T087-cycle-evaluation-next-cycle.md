# T087 — Cycle evaluation & next-cycle recommendation

**Phase:** 12 — Cycle closure & release
**Status:** ready-for-agent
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
- [ ] AT03: high Max priority with good progress → the recommendation can be Max again.
- [ ] AT14: a valid, compatible retest is reused by the next cycle, with no duplicate test week or date.
- [ ] Exactly one recommendation, not a list; "Izmeni" shows the consequences.
- [ ] Macrocycle completion only after the last cycle (guard test).
- [ ] Definition of done (README §4).

## Completion notes
_(filled in by the agent when done)_
