# T022 — Elbow tables, phase projection & pain rule

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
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
- [x] The L/P tables, projection and `proposePhase` vectors in `parity/elbow.json` pass (plus the `proposePhase` vectors in `units.json`).
- [x] Table tests:
  - L0 allows no pull above 60%;
  - EMOM interval factor gives ≥ 60 s in L0–L2;
  - forbidden families per phase.
- [x] Pain-rule tests:
  - one case per Sistem 13.4 row;
  - the worse elbow decides;
  - no automatic P2–P4 → P0.
- [x] Kover ≥ 90%.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T022-elbow-tables-projection-pain-rule

**Built (all in `android/engine/src/main/kotlin/dev/trening/engine/elbow/`):**
- `ElbowPhaseTables.kt` (`phases.ts`): `PHASE_MIN_WEEKS`, `PHASE_MIN_DAYS`, `byWeek`, `ELBOW_PHASE_TABLE` / `elbowParams` (V, I cap, F, rest factor, forbidden families, substitutions, reserve), `pullCapFor`, `azAllowed`, `DIPS_PHASE_TABLE` / `dipsParams` (pre-exercise per P phase, `StandaloneDose`, `FormulaReplacement`, cap, rest factor), `NARROW_INCLINE`, `NARROW_PUSHUP`, `fullDipsAllowed`, `elbowIndex`, `dipsIndex`. The tables are `@Serializable`.
- `PhasesAt.kt`: `phasesAt(start, history, date)` (from `elbow-policy.ts`; `DEFAULT_START_PHASES` was already in `model/`).
- `Projection.kt`: `ProjectionInput`, `ProjectionWeek`, `projectPhases`, `projectionTable` (2 weeks per phase, only `trening` weeks count, lakat deload shows at most L1).
- `PainRule.kt` (replaces T009's stub) + `PainRuleModels.kt`: `PainRule` thresholds, `classifyTraining`, `trainingPains`, `worstTraining`, `proposePhaseFor`, `proposePhase`; `ProposeOptions` got `startPhases`.

**Extension points:** T058 (modifiers, substitutions, policy) imports `elbowParams`, `dipsParams`, `pullCapFor`, `byWeek`, `azAllowed`, `fullDipsAllowed`, `NARROW_*`, `projectPhases`, `phasesAt` as they are; it builds `ElbowPolicy` in its own file (the policy interface and `NO_ELBOW_POLICY` are not part of this ticket). T038 uses `proposePhase` / `proposePhaseFor` as one input. `:app` builds the Serbian reason text (T036) from the structured `PhaseProposal`.

**Decisions:** D143 (engine: tabele lakta, projekcija i pravilo bola bez teksta obrazloženja).

**Deviations:** `PhaseProposal` has no `reason` text (the parity comparison skips `$[*].reason` only); v2 pain moments `pre_treninga` / `posle` are ignored by the legacy rule; fractional pain score is rejected by the decoder (`Int` field). The ticket line "EMOM interval factor gives >= 60 s in L0-L2" is covered as TS does it: factor 1.5 gives 60 s for L0-L1 (EMOM < 60 s forbidden), and the L2 slot-3 lower bound is `ELBOW_MIN_EMOM_SEC` (T015); L2's factor 1.25 is unchanged (parity). All details are in D143. The other `elbow.json` sections (`capFor`, `elbowCapPct`, `elbowRestFactor`, `exerciseVolume`, `floorPct`, `noMinimalPullRest`, `policy`, `prohibitBlock`, `substituteBlock`, `substituteItem`) and constants such as `EMOM_ONLY_UNTIL` belong to T058.

**Follow-ups:** none new. T058 should add the remaining `elbow.json` sections.

**How to verify (from `android/`):** `./gradlew :engine:test --tests 'dev.trening.engine.elbow.*'` and `./gradlew preCommit`. Test classes: `ElbowPhaseTablesTest` (tables, `byWeek`, `pullCapFor`, `azAllowed`, `fullDipsAllowed`, `phasesAt` vectors + table tests), `ProjectionTest` (`projectPhases`, `projectionTable` vectors + freeze/anchor cases), `PainRuleTest` (`classifyTraining`, `trainingPains`, `worstTraining`, `proposePhase` vectors from `elbow.json` and `units.json` + one case per Sistem 13.4 row, worse elbow decides, no automatic P2-P4 -> P0).
