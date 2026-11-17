# T039 — Final validator & rounding

**Phase:** 05 — Safety engine & schema freeze
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009, T022, T026
**Covers:** PRD F21.1, §4 D4, F19.2, F7 PK, F8.5; TECH §4.5 steps 9–10, §4.6, §10.4; AT05, AT19, AT28

## What to build
`validation/` `validatePlan(draft, constraints, config)`, replacing T009's stub, plus `Rounding`.

**What it checks:**
- Every item, including accessories, active rest, ABS/HIIT, supersets and complexes.
- The strictest cap per dimension wins (reps, sets, %, rest, density); caps are never multiplied together.

**How it reduces:**
- Reductions use `floor`; each set ends at `reps ≤ floor(cap × base)` (`capReps` for descending and TH/BH).
- Pyramids and ladders are rebuilt from their peak; descending sets stay non-increasing; a complex is recomputed as a whole.
- EMOM interval ≥ 60 s in L0–L2.
- A dose of 0 drops the item (`dose_zero_omitted`) or swaps in an approved variant; no forced minimum of 2.

**Fixed point:** validation and rounding repeat until nothing changes, at most 3 passes. If it doesn't converge, the block gets `assessment_required` and `validator_no_safe_solution`.

**Records:** every change emits a `Modification`.

## Context for the agent
- Inputs: the T038 `SafetyConstraints` shape (T009 types) plus the catalog tissue data (T026). If T038 isn't merged yet, build constraints in tests directly from the elbow tables.
- Modifiers never raise a dose.
- AT28: a forbidden movement hidden in HIIT, ABS or active rest must be found and removed or replaced.

## Acceptance criteria
- [x] AT05: L0 with a tolerated volume above the cap → the final dose stays ≤ the L0 cap, and may be 0.
- [x] AT19: rounding above a cap → a lower integer or the item is dropped.
- [x] AT28 tests for HIIT, ABS, active rest and superset.
- [x] Property tests (TECH §10.4, fixed seed, 1,000 cases; `slow` 10,000) over all 25 L × P combinations, bases 0–5 and 0–500, and every block kind:
  - no item above its cap;
  - no negative dose;
  - zero doses dropped;
  - valid structure;
  - modifiers never increase a dose.
- [x] Non-convergence gives `assessment_required` (test).
- [x] Deterministic including modification order; Kover ≥ 90%.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T039-final-validator-rounding

- Implementirano u `:engine` `validation/{ValidatePlan,Rounding,SafetyPass}.kt`: provera svakog clana bloka, najstrozi fazni i korisnicki plafoni, `floor` za ponavljanja i volumen, ponovna gradnja sema, EMOM interval, pauze, nedeljni broj dana vuce i fiksna tacka u najvise tri prolaza. Svaka promena ima `Modification`; kompleks bez sigurnog clana se izostavlja kao celina.
- T038 `SafetyConstraints.forbids` i `PhaseCaps` su direktan ulaz. Sledeci tiketi zovu `Engine.validatePlan`; T058 ostaje vlasnik odobrenih lakat zamena, bez njihove implementacije ovde. Prazni informativni `tekst`/`test` i ABS/HIIT placeholder blokovi se cuvaju.
- Odluka: `D??-engine` (broj dodeliti posle rebase-a). Nema promene javnog modela. Konzervativno izostavljanje kompleksa umesto zamene je dozvoljen izbor tiketa kad odobrena varijanta nije dostupna.
- Provera: iz `android/` `./gradlew :engine:test --tests dev.trening.engine.validation.ValidatePlanTest` i `./gradlew preCommit` (zeleno u worktree-u pre integracije); `validation` paket je iznad 90% Kover praga. Test sadrzi fiksni seed 1.000 i `slow` 10.000, svih 25 L×P kombinacija i svih vrsta bloka. Koordinator ponavlja `preCommit` posle rebase-a i radi ff-only merge.
