# T011 — Bases: maxes, derived values, band & minimums

**Phase:** 03 — Contracts, catalog & shells
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T004
**Covers:** TECH §4.2 (`bases.ts`); PRD F2.4, F2.5; Sistem 2.4, 3

## What to build
`bases/Bases.kt`, ported from `web/src/lib/engine/bases.ts`. It decides which base value each exercise uses:
- `resolveMaxes`;
- derived maxes: N = ⌈0.8 × Z⌉, Zs = ⌈1.1 × Z⌉, Ps = ⌈1.2 × P⌉;
- the band and minimum rules: Z, Zs, N or P < 5, S < 15, A < 10 → band retest;
- BUR fallback: a Beast EMOM with burpees uses a fixed 5 reps;
- AZ < 5 or empty → plan "without absolute pull-up";
- the RIR bonus.

## Context for the agent
- Derived values carry a flag saying they are derived; they're never presented as measured (F2.5).
- This is legacy behaviour (TS 1.1.0). The v2 observed/estimated/training-max split is T028; don't mix it in here.
- Port `bases.test.ts`.

## Acceptance criteria
- [x] Every vector in `parity/bases.json` passes.
- [x] Tests for each derived formula, each minimum threshold, BUR missing and AZ < 5.
- [x] Derived values are flagged in the output.
- [x] Kover ≥ 90% for `bases/`.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T011-bases

**Built:** `android/engine/src/main/kotlin/dev/trening/engine/bases/Bases.kt` (package `dev.trening.engine.bases`): `resolveMaxes(tests, ResolveOptions)`, `deriveMax`, `bandRetestRequired(tests, elbowMode)`, `testedCodes(elbowMode, includeBurpi)`, `maxTable`, constants (`DERIVATIONS` N=ceil(0.8Z), Zs=ceil(1.1Z), Ps=ceil(1.2P); `MINIMUMS` Z/Zs/N/P 5, S 15, A 10; `AZ_MIN`, `BUR_FALLBACK_REPS`, `RIR_BONUS`, ...), result types `ResolvedMaxes` (`bezAZ`, `burFallback`, `noDipsMax`, `ignored`, `missing`, `bandRetest`) and `BandRequirement`. Derived values are flagged: `EffectiveMax.isDerived` (extension, `source == IZVEDENO`) plus `derivedFrom`/`factor`.

**Extension points:** later tickets (T015 schedule, T021 test week, T028 v2 bases) import from `dev.trening.engine.bases`; `ResolvedMaxes.values` is a `MaxTable`. T028 should wrap/extend, not edit the legacy functions.

**Decisions:** D123 (engine: port baza i oblik izlaza).

**Deviations:** none from TS behaviour. A non-integer test value (16.5) cannot be expressed because `TestInput.value` is `Int?` (D119); the parity test treats that vector as "rejected by type". TS `RangeError` is `IllegalArgumentException`.

**Follow-ups:** none. `web/` untouched; no new parity fixtures were needed (`parity/bases.json` from T002 already had all vectors).

**How to verify (from `android/`):** `./gradlew preCommit` (green); `./gradlew :engine:test --tests 'dev.trening.engine.bases.*'`. `BasesParityTest` runs all 68 vectors of `parity/bases.json` (4 constants checks, 8 bandRetestRequired, 14 deriveMax, 37 resolveMaxes, 5 testedCodes); `BasesTest` (36) ports `bases.test.ts` plus each formula, each minimum threshold (both sides), BUR missing, AZ < 5/empty/5, empty band, elbow cases. Kover line coverage of `bases/` is 99% (124/125).
