# T005 — Canonical JSON, SHA-256 & parity test harness

**Phase:** 02 — Foundations
**Status:** done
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
- [x] Every vector in `parity/canonical.json` (č/ć/š/ž/đ, emoji, `0.1`, `1e21`, `-0`, nested objects) gives an identical canonical string and SHA-256.
- [x] For every `parity/cycle-*.json` case, the hash of the raw `input` equals the fixture's `inputsHash`.
- [x] Comparator tests:
  - null vs missing is equal;
  - `1` vs `1.0` is equal;
  - an ignored path is skipped;
  - a real difference is reported with its JSON path.
- [x] An exception entry suppresses only its own case and path, and only when it has a decision reference; any unlisted difference fails.
- [x] Kover ≥ 90% for `canonical/`.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-15, branch ticket/T005-canonical-harness

**Built**
- `:engine` main `dev.trening.engine.canonical.Canonical` (one file): `canonicalJson(JsonElement)`, `sha256Hex`, `inputsHash`, `legacyInputsHash(kind, input, extra)` (the TS envelope, see below), `formatNumber(Double)` (ECMAScript `Number::toString`, shortest round-trip via `BigDecimal` 1-17). Pure: `MessageDigest` only, no `Double.toString`, `round`, `Locale`, clock or `Random`. Kover for `canonical/`: 92 of 92 lines.
- Test harness, package `dev.trening.engine.testing` in `android/engine/src/test/kotlin` (plain shared test package, no `testFixtures`, so **`build.gradle.kts` is untouched** and no conflict with T004 is expected):
  - `Fixtures`: `text`, `json`, `jsonObject`, `textOrNull`, `list(dir, prefix)` (sorted resource paths).
  - `JsonComparator` / `JsonDifference` / `JsonPath` (+ patterns with `*` and `[*]`): `differences`, `firstDifference`; `null` = absent, numbers numeric, ignored paths (default `$.engineVersion`), JSON path of every difference.
  - `ParityExceptions` / `ParityException` (`parity-exceptions.json`, optional file in test resources) and `JsonParity.compare` / `assertEqual(case, expected, actual, ignoredPaths, exceptions)`.
  - Tags: `@Golden`, `@Parity`, `@Property`, `@V2`, `@Slow` (JUnit `@Tag` meta-annotations, constants in `Tags`).
- Tests: `canonical/CanonicalParityTest` (all `canonical.json` vectors, SHA-256 block-boundary vectors, rejected numbers, legacy hash of all 171 cycle/recompute/testweek fixtures), `canonical/CanonicalTest` (number/escape units, Kotest property), `testing/HarnessTest` (comparator, exceptions, loader, tags).

**How later engine tests use the harness**
- Load: `Fixtures.jsonObject("parity/cycle-....json")`; encode the Kotlin output to a `JsonElement` (`Json.encodeToJsonElement`), then `JsonParity.assertEqual(case.name, fixture["output"], actual, exceptions = ParityExceptions.load())`. Mark the class `@Parity` (or `@Golden`, `@V2`, `@Slow`, `@Property`).
- Build `inputsHash` in the port with `Canonical.legacyInputsHash("cycle", inputElement + resolved template)`; v2 uses `Canonical.inputsHash(JsonObject{input, ruleConfigId, overrides, on})`.
- To tolerate a known difference add an entry to `android/engine/src/test/resources/parity-exceptions.json` (`case`, `path`, `reason`, `decision: "D123"`); without a valid decision reference the entry is rejected. `exceptions.unused()` lists stale entries (a test may assert it is empty).
- For fixtures with `error` compare `type` and `code` only (D109); error cases have `inputsHash: null`.

**Decisions:** D120 (engine: canonical JSON, legacy hash envelope, harness layout, exception semantics).

**Deviations**
- The ticket says the hash of the raw `input` equals the fixture `inputsHash`. In the fixtures (and in TS `generate.ts`) the hash is over the envelope `{kind, engineVersion: "1.1.0", input: {...input, template}, ...}` (`inputsHashPreimage`). The test therefore builds that envelope from the raw `input` and checks the hash; the ticket's TECH wording "sha256(JCS(CycleInput))" is a simplification. Error fixtures (`inputsHash: null`) are checked against their preimage only.
- Harness lives in `src/test` rather than `testFixtures` (no build file change).

**Follow-ups**
- The port tickets that produce `GeneratedPlan` (T-engine legacy generator) must map `template` resolution before calling `legacyInputsHash`.
- No `parity-exceptions.json` exists yet; the first port ticket that needs one creates it.
- Shortest-digits search follows TECH 4.9 literally (nearest p-digit value); it can in theory miss a shorter non-nearest candidate at a power-of-two boundary. Not reachable by any fixture or property test run.

**How to verify (from `android/`)**
- `./gradlew :engine:test` (245 tests, all green) and `./gradlew preCommit` (green, includes `:engine:koverVerify`).
- Classes: `CanonicalParityTest`, `CanonicalTest`, `HarnessTest`.
