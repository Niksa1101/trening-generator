# T073 — Golden & Sistem validation tests, Kover gate

**Phase:** 09 — Week builder & onboarding
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T068
**Covers:** TECH §10.2, §10.8; PRD §2, F2 PK, AT24, AT25; Sistem 1.1, 1.3, 4D, 7, 10, 11, 13.4

## What to build
The full golden and Sistem test suite on the legacy generator, plus the coverage gate.

**Golden days:**
- Letnji, Beast and Zimski: 36 days, including 12 MAXXING days (D69);
- maxes from the data;
- ±1 tolerance only for the documented exceptions in the fixture (Sistem 11, D19 / D23 / D24 / D69).

**Sistem examples:**
- the Sistem 10 example: Z 20, P 30 → week 2 `5×18`, `5×12`; week 3 `4×21`, `4×14`;
- the Sistem 11 validation examples as parameterized tests.

**Schedule mapping golden:** 6 → 5 days, alternating slot, an omitted day never appears elsewhere, the pre-heavy cap, and penalty outside slot 1 → flat 70%.

**Elbow golden:**
- the L0 caps;
- P0 substitutions;
- `max(2, round(s × V))` and peak × √V;
- tolerated dose;
- growth ≤ 15%;
- elbow deload;
- MAXXING in L0/P0: no penalty, no BH, no dips.

**Pain rule:** the Sistem 13.4 table.

**Determinism:** the same input gives the same `inputsHash` and an identical output.

**Coverage:** Kover ≥ 90% lines over all of `:engine`, enforced in `preCommit` (already wired in T001; make sure it now measures the full engine).

## Acceptance criteria
- [ ] Every golden, Sistem, mapping, elbow and pain-rule test passes; exceptions are only those listed in the fixture.
- [ ] AT25: MAXXING D36–49 passes, with no invented % rules and no Intenzitet phase.
- [ ] `./gradlew :engine:koverVerify` ≥ 90% lines.
- [ ] The per-package Kover rule (`groupBy = PACKAGE`, ≥ 90%, added by T091, D141) stays green after T020–T073 replace the stubs; if a package with generated serializers or thin data classes falls below, fix it with tests, never by lowering the bound.
- [ ] Tests are tagged (`golden`, `parity`, `property`, `slow`).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-23, branch ticket/T073-golden-sistem-tests-kover

_(filled in by the agent when done)_
