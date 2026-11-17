# T038 — Injury engine: evaluateInjury & hard stop

**Phase:** 05 — Safety engine & schema freeze
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009, T022
**Covers:** PRD F7.1, F7.2, F7.4, F7.8, F17, §4 (D5, D7, D11, D13), F22.1; TECH §4.4 (`evaluateInjury`), §4.5 step 5; AT04 (engine), AT11, AT12

## What to build
`injury/` `evaluateInjury`, replacing T009's stub.

**Activation and tightening:**
- Elbow mode can be switched on at any time and applies immediately.
- It starts at L0/P0, unless the last confirmed phases can be carried over safely: no worsening and a fresh pain log (F7.2).
- Tightening applies immediately.

**Hard stop**, using the DB `safety_symptom` list:
- sharp pain, tingling or numbness, new swelling, sudden weakness, progressive or night pain → stop the affected work and recommend a medical assessment;
- chest pain, fainting, severe breathlessness, palpitations with symptoms → stop the training and recommend urgent care.

It outputs a `safety_action`. There is **no override** (AT11).

**`SafetyConstraints`** for the validator and the pipeline:
- caps per phase;
- forbidden families and exercises, including inside ABS/HIIT, active rest, supersets and accessories;
- tolerated dose as a **reference, not a floor** (D11); the final dose may be 0;
- `user_restriction` limits;
- penalty forbidden in every L phase (D13).

**L/P proposals with the full criteria:**
- at least 2 weeks in the phase;
- stable tolerance during the session and the next day;
- function and ROM;
- the planned dose done with good technique;
- no adverse trend;
- complete data: without the morning log there is no forward step (AT12);
- one pain value ≤ 3 is not enough.

**Also:**
- immediate regression without waiting;
- L and P are independent;
- `assessment_required` when it's uncertain;
- `proposePhase` (T022) is one of the inputs.

## Context for the agent
- Pure engine, codes and arguments only. Stopping the remaining sets in a session and the safety revision are app work (T079).
- Hashimoto is context only: it never lowers the load automatically (F13.3).

## Acceptance criteria
- [ ] AT11: good readiness plus tingling → hard stop; the output has no override path.
- [ ] AT12: no morning log → no forward proposal, and the missing input is reported.
- [ ] AT04 engine part: constraints apply to the remaining sets of the current day.
- [ ] One pain ≤ 3 alone doesn't move a phase forward; P never goes automatically to P0 from P2–P4; L and P decide independently.
- [ ] Carry-over only when safe, otherwise L0/P0 (tests).
- [ ] Deterministic; Kover ≥ 90%.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T038-injury-engine-hard-stop
