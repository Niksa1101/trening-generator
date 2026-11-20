# T037 — Blocks II: complex kinds

**Phase:** 05 — Safety engine & schema freeze
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T020
**Covers:** TECH §4.2 (`blocks.ts`); Sistem 4, 5, 7.3 (MAXXING); PRD §3.2, F5.3; D69, D70

## What to build
The second half of the `blocks.ts` port: the complex kinds that T020 left as `TODO("T037")` stubs. Each is filled in its own `blocks/kinds/` file:
- `superset`;
- `kompleks`;
- `emom`;
- `kruzni`, including the circular EMOM with reps decreasing each round;
- `active_rest`;
- `th_bh`: holds such as `4 + 5s TH + 3 + 5s TH + 2`;
- `penalty`;
- the `abs` / `hiit` expansion hooks.

## Context for the agent
- Reuse T020's shared helpers (listed in its completion notes); don't duplicate them.
- After this ticket the dispatcher has no stubs left.
- Elbow restrictions on these kinds (no penalty or BH in L0/L1, EMOM interval) are T058; v2 caps are T039.

## Acceptance criteria
- [x] Every `parity/blocks.json` vector for these kinds passes, with and without modifiers.
- [x] No `TODO("T037")` remains; `expandBlock` covers every `BlockKind` (test).
- [x] The rest of `blocks.test.ts` is ported and passes.
- [x] Kover ≥ 90% for `blocks/`.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T037-blocks-complex-kinds

**Built (`android/engine/src/main/kotlin/dev/trening/engine/blocks/`):** Filled all nine `kinds/` stubs: superset, kompleks, emom (including `roundOffsets` and per-round formulas), kruzni, active_rest, th_bh, penalty, abs and hiit. Superset/kompleks reuse T020 `expandStraightSets`; TH/BH and penalty reuse `descendingItem`. `Kruzni.kt` has the internal `expandCircuit` shared by kruzni/ABS/HIIT. ABS/HIIT empty placeholders remain the T046 library hook. The dispatcher had already been exhaustive; it now has no stub branches.

**Tests:** `BlocksParityTest.PENDING_KINDS` and `BlocksDispatcherTest.pending` are empty. `BlocksDispatcherTest` checks every `BlockKind` returns its kind. New `BlocksComplexTest` ports the remaining complex-kind cases from `web/tests/engine/blocks.test.ts`: labels and dosing, EMOM with and without offsets/modifiers, circular MAXXING EMOM, ABS/HIIT and placeholders, active rest, TH/BH and penalty, and invalid inputs. The existing `BlocksTest` covers shared helpers.

**Decision:** D147 (shared circuit expansion and the existing D69 representation of circular EMOM).

**Deviations:** None from TS 1.1.0 for the supported modifiers. As T020/D145 specifies, parity vectors requiring `elbowBlockModifiers` are still skipped until T058; T037 does not implement elbow policy or v2 caps (T039). `BlocksParityTest` ran 1,212 cases: 608 passed and 604 skipped for T058, with no failures.

**Follow-ups:** T046 expands ABS/HIIT library placeholders; T058 connects `ElbowModifiersSupport.elbowModifiers` and reruns the skipped parity vectors. T039 handles v2 final caps and rounding.

**Verification (from `android/`):** `./gradlew :engine:test --tests 'dev.trening.engine.blocks.*'`, `./gradlew :engine:koverVerify :engine:koverXmlReport`, and `./gradlew preCommit` passed in the isolated worktree. Kover line coverage: `blocks` 281/282 (99.6%), `blocks.kinds` 284/285 (99.6%). No instrumented test is named in this ticket. The coordinator reruns `preCommit` after rebasing on the latest `main` and performs the ff-only merge.
