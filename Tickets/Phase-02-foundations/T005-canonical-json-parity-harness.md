# T005 — Canonical JSON, SHA-256 & parity test harness

**Phase:** 02 — Foundations
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T001, T002
**Covers:** TECH §4.9, §10.1, §10.3; D15, D85

## What to build
Two things:
- `canonical/` in `:engine`: RFC 8785 (JCS) over `JsonElement` plus SHA-256. It produces exactly what TS `canonicalJson` produces.
- A shared **test harness** that every engine test uses:
  - a fixture loader for test resources;
  - a JSON tree comparator: null ≡ absent, numbers compared numerically, configurable ignored paths such as `engineVersion`, and the JSON path of the first difference;
  - support for `parity-exceptions.json`: each entry has a case, a path, a reason and a decision reference;
  - JUnit 5 tags: `golden`, `parity`, `property`, `v2`, `slow`.

## Context for the agent
- Number formatting follows ECMAScript `Number::toString`: the shortest round-trip, found by trying `BigDecimal` precision 1–17. Don't use `Double.toString`. `-0` becomes `0`; non-finite numbers throw. Keys are sorted by UTF-16 code units.
- `inputsHash` (legacy) = `sha256(JCS(CycleInput))`. Computing it from the raw input JSON element is enough here, because model types come from T004, which runs in parallel.
- Put the harness where all engine test classes can use it (e.g. a `testFixtures` source set or a shared test package). The harness must not depend on T004's model types.
- `MessageDigest` only. No I/O in main code; the loader is test-only.

## Acceptance criteria
- [ ] Every vector in `parity/canonical.json` (č/ć/š/ž/đ, emoji, `0.1`, `1e21`, `-0`, nested objects) gives an identical canonical string and SHA-256.
- [ ] For every `parity/cycle-*.json` case, the hash of the raw `input` equals the fixture's `inputsHash`.
- [ ] Comparator tests:
  - null vs missing is equal;
  - `1` vs `1.0` is equal;
  - an ignored path is skipped;
  - a real difference is reported with its JSON path.
- [ ] An exception entry suppresses only its own case and path, and only when it has a decision reference; any unlisted difference fails.
- [ ] Kover ≥ 90% for `canonical/`.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-15, branch ticket/T005-canonical-harness

_(filled in by the agent when done)_
