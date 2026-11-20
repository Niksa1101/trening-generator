# T014 — Template: Zimski MAXXING

**Phase:** 03 — Contracts, catalog & shells
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T004
**Covers:** Sistem 7.3 (incl. "MAXXING faza"), 11; PRD §3.2, F14.1; TECH §4.2 (`templates/zimski.ts`); D69, D70, D83

## What to build
The Zimski template `zimski_maxxing_v2` as data, filling T004's placeholder object. It has three phases:
- Adaptation: weeks 2–3, D8–21;
- Endurance: weeks 4–5, D22–35;
- MAXXING: weeks 6–7, D36–49:
  - top sets of Zs at 90 → 105%;
  - TH/BH holds `4 + 5s TH + 3 + 5s TH + 2`;
  - JR and 1-N-N-1 pyramids;
  - penalty sets;
  - N + A superset and a descending pyramid;
  - circular EMOM with reps decreasing each round;
  - leg complexes of 3–4 exercises;
  - ABS-HIIT 3.

## Context for the agent
- MAXXING from data is the **only** Zimski version. `zimski_design_v1` (the Intenzitet phase) is not ported (D83).
- Port from `web/src/lib/engine/templates/zimski.ts` without changing values; fill only your own file (D105).
- The `th_bh` and `penalty` block kinds are expanded in T037; here they are only specs.

## Acceptance criteria
- [x] Serialized Zimski equals `parity/templates/zimski*.json`.
- [x] The registry returns it for `zimski_maxxing_v2`; nothing references `zimski_design_v1`.
- [x] `weeks` / `days` are a `val` or `by lazy`, never a getter that rebuilds the template on every call (review T090).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T014-template-zimski-maxxing

**Built:** `android/engine/src/main/kotlin/dev/trening/engine/templates/ZimskiTemplate.kt` (only file with data; `Templates.kt` untouched). Port of `zimski.ts` without changing values: Adaptation (weeks 2-3), Endurance (4-5, `PhaseParams` per week), MAXXING (6-7: top sets 90 -> 105% Zs, `ThBh` TH/BH holds, JR and 1-N-N-1 pyramids as `Jr`/`Ladder`, `Penalty`, N + A superset, descending pyramid, circular EMOM with `roundOffsets`, leg complexes, ABS-HIIT placeholders with `combo`). `weeks` and `weeksWithoutAZ` are `by lazy` (build once). `zimski_design_v1` is not ported (D83).

**Extension points:** `ZimskiTemplate.weeks` / `weeksWithoutAZ`; `th_bh` and `penalty` are specs only (T037 expands them).

**Decisions:** D134 (engine: Zimski as `lazy` data and `weeksWithoutAZ`).

**Deviations:** none in values. The fixture is `android/engine/src/test/resources/parity/templates/zimski.json` (not a top-level `parity/` folder). Zimski has no AZ, so `weeksWithoutAZ` equals `weeks` (fixture confirms). The code agrees with T004 completion notes.

**Follow-ups:** none. Beast/Letnji removed their own rows from `TemplatesRegistryTest`'s placeholder map; I removed only the ZIMSKI row, so the main agent should drop the map/loop when rebasing if it ends up empty.

**How to verify (from `android/`):** `./gradlew preCommit`; tests `ZimskiTemplateTest` (parity `weeks` and `weeksWithoutAZ` vs TS fixture, structure, MAXXING blocks, lazy identity), `TemplatesRegistryTest`.
