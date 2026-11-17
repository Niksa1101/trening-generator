# T022 — Elbow tables, phase projection & pain rule

**Phase:** 04 — Engine logic, data areas & lock
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T010
**Covers:** PRD F7.2–F7.8, §4 D5, D6, D11; Sistem 13.2–13.6; TECH §4.2 (`elbow-policy.ts`, `elbow/{phases,projection,pain-rule}.ts`), §4.5 (`proposePhase`)

## What to build
The elbow-mode tables and rules in `elbow/`:
- **Policy tables** (`elbow-policy.ts`, `elbow/phases.ts`):
  - for L0–L4: V factor per pattern, I cap, F, rest factor, forbidden families and exercises;
  - for P0–P4: the pre-exercises that replace dips;
  - minimum phase duration.
- **Projection** (`elbow/projection.ts`): future weeks are projected at 2 weeks per phase, without jumps.
- **Pain rule** (`elbow/pain-rule.ts`) and `proposePhase`, replacing T009's stub:
  - looks only at the window since the last confirmed change, with ≥ 14 days and ≥ 3 trainings;
  - the worse elbow and the worse side decide;
  - Sistem 13.4 table: forward / repeat / back;
  - the P phase never goes automatically back to P0 from P2–P4.

## Context for the agent
- `elbow-policy.ts` imports only the `BlockModifiers` type from blocks (now in `model/`, T004), so this doesn't wait for the block port.
- Elbow modifiers, substitutions and the full policy come in T058. The v2 injury engine (T038) uses `proposePhase` as one of its inputs.
- Legacy behaviour must match TS 1.1.0. Stricter PRD v2 rules (D11 tolerated dose as a reference, AT12 morning log) belong to T038/T039.

## Acceptance criteria
- [ ] The L/P tables, projection and `proposePhase` vectors in `parity/elbow.json` pass (plus the `proposePhase` vectors in `units.json`).
- [ ] Table tests:
  - L0 allows no pull above 60%;
  - EMOM interval factor gives ≥ 60 s in L0–L2;
  - forbidden families per phase.
- [ ] Pain-rule tests:
  - one case per Sistem 13.4 row;
  - the worse elbow decides;
  - no automatic P2–P4 → P0.
- [ ] Kover ≥ 90%.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T022-elbow-tables-projection-pain-rule
