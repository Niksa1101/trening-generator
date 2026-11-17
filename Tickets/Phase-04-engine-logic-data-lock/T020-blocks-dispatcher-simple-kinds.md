# T020 — Blocks I: dispatcher, shared expansion & simple kinds

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T010, T011
**Covers:** TECH §4.2 (`blocks.ts`); Sistem 4, 5; PRD F3.2; D105

## What to build
`blocks/Blocks.kt`, the first half of the `web/src/lib/engine/blocks.ts` port (1066 lines):
- `expandBlock` / `expandBlocks`, with an exhaustive dispatcher over every `BlockKind`;
- shared expansion helpers and `BlockModifiers` application;
- the simple kinds, each in its own file under `blocks/kinds/`: `ravne`, `top_backoff`, `silazne`, `piramida_silazna`, `piramida_puna`, `lestvica`, `talas`, `tempo`, `myo`, `jr`, `ladder`, `tekst`, `test`.

## Context for the agent
- The complex kinds (`superset`, `kompleks`, `emom`, `kruzni`, `active_rest`, `th_bh`, `penalty`, `abs`, `hiit`) are routed to per-kind files that contain `TODO("T037")` stubs. T037 fills only those files.
- Keep every shared helper the complex kinds will need in this ticket's files, and list them in completion notes for T037.
- Rounding here is legacy `ceil` (D4); v2 floor/caps belong to the validator (T039).

## Acceptance criteria
- [x] Every `parity/blocks.json` vector for the simple kinds passes, with and without modifiers.
- [x] The dispatcher handles every `BlockKind` value (exhaustive `when`); complex kinds throw `NotImplementedError("T037")` (tested).
- [x] The relevant parts of `blocks.test.ts` are ported and pass.
- [x] Kover ≥ 90% for the implemented files.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T020-blocks-dispatcher-simple-kinds

**Built (`android/engine/src/main/kotlin/dev/trening/engine/blocks/`, package `dev.trening.engine.blocks`):**
- `Blocks.kt`: public `expandBlock(spec, maxes, ctx)` / `expandBlocks(specs, maxes, ctx)` with an exhaustive `when` over `BlockSpec`.
- `kinds/`: one file per kind. Implemented: `Ravne`, `Tempo`, `TopBackoff`, `Silazne`, `PiramidaSilazna`, `PiramidaPuna`, `Lestvica`, `Talas`, `Myo`, `Jr`, `Ladder`, `Tekst`, `Test` (`Pyramids.kt` holds the shared pyramid/ladder flow). Stubs with `TODO("T037")`: `Superset`, `Kompleks`, `Emom`, `Kruzni`, `ActiveRest`, `ThBh`, `Penalty`, `Abs`, `Hiit` (`internal fun expand<Kind>(env: ExpandEnv, spec: BlockSpec.<Kind>)`).
- Shared helpers for T037 (all `internal`): `ExpandEnv` (maxes, mods, kind, template, position, mutable `meta`; `env.block(defaultLabel)` snapshots `meta`, so write `meta` before calling it), `draft`, `substitute`, `finalizeItem`, `emptyItem`, `toFormula`, `rest`, `withRest`, `capPct`, `volumeQuery`, `dosingCount`, `baseOf`, `baseValue`, `maxPlanned`, `assertPositiveInt`, `invalidSpec`/`invalidItem`/`missingMax`, `BLOCK_LABELS`, `descendingItem` (th_bh, penalty), `resolvePeak`, `schemeItems`, `expandStraightSets` (superset/kompleks: `env.expandStraightSets(items, sets, rest) { "Superset ×$it" }`), `DEFAULT_STEP_PCT`, and meta writers `jsonInt(s)`, `jsonOf(serializer, v)`, `putSetFormulas`, `putRestExtra`, `jsonIntOrNull`. EMOM/kruzni/abs/hiit/active_rest have no extra shared helper; port them from `blocks.ts` using these.
- `model/BlockMeta.kt`: added `MetaKeys.HOLD`.

**Decisions:** D145 (file layout, shared base for T037, skipped elbow vectors).

**Deviations / differences:** the ticket says the stubs already exist, they did not, so this ticket created them. `parity/blocks.json` vectors with `kind: "elbow"` (and `compose` containing it) are skipped with `assumeTrue` (372 of 748 dynamic tests show as skipped) because `elbowBlockModifiers` is T058. **T058 must set `ElbowModifiersSupport.elbowModifiers` (test source) to build the modifiers from the descriptor (`elbow`, `dips`, `elbowWeek`, `dipsWeek`, `factor`, `tolerated`, `maxes`) and re-run `BlocksParityTest`.** **T037 must empty `BlocksParityTest.PENDING_KINDS` and `BlocksDispatcherTest.pending`, and port the complex-kind tests from `blocks.test.ts` (superset/kompleks label tests, EMOM, kruzni, ABS/HIIT, active rest, MAXXING blocks, modifiers for emom/kruzni).** `legacy/TestWeekBlocks.kt` (T021, D142) duplicates the `test`/`tekst` branches; T068 may switch to `expandBlocks`.

**Follow-ups:** none new beyond the two above.

**How to verify (from `android/`):** `./gradlew preCommit` (green). `./gradlew :engine:test --tests 'dev.trening.engine.blocks.*'`: `BlocksParityTest` (all simple-kind vectors of `parity/blocks.json` with `none`, `slot` and slot-only `compose` modifiers, plus `expandBlocks`), `BlocksTest` (47: port of the simple-kind and modifier parts of `blocks.test.ts` plus error codes, BUR fallback, `test` kind), `BlocksDispatcherTest` (every `BlockKind`; complex kinds throw `NotImplementedError` mentioning T037). Kover line coverage: `blocks` 281/282, `blocks.kinds` 184/184.
