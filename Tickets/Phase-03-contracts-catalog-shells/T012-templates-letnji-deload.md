# T012 — Templates: Letnji & deload

**Phase:** 03 — Contracts, catalog & shells
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T004
**Covers:** Sistem 7.1, 9.2–9.4; TECH §4.2 (`templates/letnji.ts`, `templates/deload.ts`); PRD §3, F3.3

## What to build
The Letnji template (`letnji_v1`, 6 development weeks) and the deload templates, as data, filling the placeholder objects T004 registered.

## Context for the agent
- Templates are data (`val` lists of `TemplateDay`/`BlockSpec`); the block logic is shared and comes in T020/T037. Port from `web/src/lib/engine/templates/{letnji,deload}.ts` without changing values.
- Fill only your own template files; don't edit the registry (D105).
- Numbers come from percentages and bases, never fixed reps from the source data (PRD F14.1).

## Acceptance criteria
- [x] Serialized Letnji equals `parity/templates/letnji*.json`; deload equals its fixture.
- [x] The registry returns them for their template ids.
- [x] `weeks` / `days` are a `val` or `by lazy`, never a getter that rebuilds the template on every call (review T090).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T012-templates-letnji-deload

**Built (all in `android/engine/src/main/kotlin/dev/trening/engine/templates/`):**
- `LetnjiTemplate.kt`: `letnji_v1`, weeks 2-7 (6 development weeks) as `override val weeks = (2..7).map(::week)`, a straight port of `letnji.ts` (helpers `straight/pair/emom/abs/hiit`, `heavyDay`, `legsDayA/B`, `supersetDay`, `pyramidDay`, `emomDay` are private members of the object). `heavyGrip` is written by hand per day (as in TS), not derived with `templateDay`. `weeks` is declared last in the object body, because it is built from the private constants above it.
- `DeloadTemplate.kt`: `deload1/deload2` per `TemplateId` (Letnji standard, Beast: D1 2 sets + 1 round EMOM + burpi EMOM in week 2, Zimski: 4 sets in D8). Built once into `byTemplate`; `weeks(template)` is a map lookup, so the same list is returned on every call.
- Tests: `LetnjiTemplateTest` (7: model equality and serialized-JSON equality with `parity/templates/letnji.json`, `weeksWithoutAZ`, registry, `assertSame` on repeated calls, days/priorities, ABS/HIIT levels), `DeloadTemplateTest` (5: all three templates against `deload.json` incl. the without-AZ variant, registry, per-template adjustments). `TemplatesRegistryTest`: removed the "placeholder throws" expectations for Letnji and deload (T013/T014/T021 remove theirs the same way).

**Extension points:** T020/T037 (block logic), T015 (schedule mapping) and T068 (legacy generator) read `Templates.getTemplate(TemplateId.LETNJI)` / `Templates.getDeload(id)`; both are filled and need no further changes. The registry (`Templates.kt`) was not touched.

**Decisions:** none new (no deviations needing one).

**Deviations from the ticket/blockers:** none. T004's code matched its notes. Private helper names (`straight`, `pair`, `abs`, ...) are members of the object, not top-level, so they cannot clash with the helpers in the Beast/Zimski files written in parallel. Deload meta keys `rotate` and `levels` are private constants in `DeloadTemplate` (not added to the shared `MetaKeys`); `beepIntervalSec` uses `MetaKeys.BEEP_INTERVAL_SEC`.

**Follow-ups:** `rotate` (deload 1 EMOM, "each interval the next exercise") has no consumer yet: T020/T037 (the EMOM block expansion) must read `meta.rotate`; if they add it to `MetaKeys`, `DeloadTemplate` can switch to it.

**How to verify (from `android/`):** `./gradlew preCommit` (green); `./gradlew :engine:test --tests 'dev.trening.engine.templates.*'`.
