# T013 — Template: Beast

**Phase:** 03 — Contracts, catalog & shells
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T004
**Covers:** Sistem 7.2; TECH §4.2 (`templates/beast.ts`); PRD §3, F3.4 (slot table)

## What to build
The Beast template (`beast_v1`, 7 development weeks) as data, filling T004's placeholder object. It includes the week 2–3 structure (D8-, D10- and D12-type days) and the week 4+ structure (Days 1, 3, 4, 6), with the per-template slot priority list from F3.4.

## Context for the agent
- Port from `web/src/lib/engine/templates/beast.ts` without changing values; fill only your own file (D105).
- BUR-dependent items keep their TS form; the fallback logic is in bases (T011).

## Acceptance criteria
- [x] Serialized Beast equals `parity/templates/beast*.json`.
- [x] The registry returns it for `beast_v1`.
- [x] `weeks` / `days` are a `val` or `by lazy`, never a getter that rebuilds the template on every call (review T090).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T013-template-beast

**Built:** `android/engine/src/main/kotlin/dev/trening/engine/templates/BeastTemplate.kt` now holds the full `beast_v1` data (7 development weeks, cycle weeks 2-8: `lestvice` 2-3 with D8/D9/D10/D12/D13 days, `talas` 4-6 and `vrh` 7-8 with the 6-day layout). Values ported 1:1 from `web/src/lib/engine/templates/beast.ts`; `Templates.kt` untouched. `weeks` is `by lazy`, and `BeastTemplate.weeksWithoutAZ` (TS `BEAST_WEEKS_BEZ_AZ`) is `by lazy` from `withoutAZ(weeks)`. Upper day priorities and `heavyGrip` come from `templateDay` (PRD F3.4); ABS placeholders use level `min(6, week - 1)`.

**Extension points:** `Templates.getTemplate(TemplateId.BEAST)` / `Templates.byVersion("beast_v1")` return it; T015 reads `weeks`/`days` (priority, heavyGrip), T020 consumes the blocks. The BUR fallback stays in `bases` (T011).

**Decisions:** D133 (engine: Beast as `lazy` data and `weeksWithoutAZ`).

**Deviations:** none from `beast.ts`. Code vs. blocker notes: T004 matched (placeholder object, `templateDay`, `withoutAZ`, `absPlaceholder`); no differences found. `TemplatesRegistryTest` was edited by one line (Beast no longer throws `NotImplementedError`); T012/T014 will touch adjacent lines of the same map, so on rebase keep both removals.

**Follow-ups:** none.

**How to verify (from `android/`):** `./gradlew preCommit` (green); `./gradlew :engine:test --tests 'dev.trening.engine.templates.BeastTemplateTest'`. `BeastTemplateTest` compares serialized `weeks` and `weeksWithoutAZ` with `parity/templates/beast.json` (numeric JSON comparison), and checks metadata, registry lookup, `lazy` identity, day structure/priorities/heavyGrip and ABS levels. `ModelRoundTripTest` and `TemplatesRegistryTest` (withoutAZ/heavyGrip parity) keep passing.
